import Foundation
import Observation

struct SaveJob: Equatable, Sendable {
    enum Phase: Equatable, Sendable {
        case preparing
        case running
        case done
        case failed
    }

    var phase: Phase
    var fileName: String
    var received: Int64 = 0
    var total: Int64 = 0
    var error: ErrorInfo?
}

struct SaveTaskKey: Sendable {
    let fileId: Int64
    let fileName: String
}

@MainActor
@Observable
final class FileSaveStore {
    static let shared = FileSaveStore()

    private(set) var jobs: [Int64: SaveJob] = [:]

    @ObservationIgnored private let driver = SDKClient.shared.makeFileSaver()
    @ObservationIgnored private var backgroundCompletion: (() -> Void)?

    nonisolated static var documents: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
    }

    func fileName(_ raw: String) -> String {
        driver.saveName(raw)
    }

    func savedURL(_ raw: String) -> URL? {
        let url = Self.documents.appendingPathComponent(driver.saveName(raw))
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    func start(titleId: Int64, fileId: Int64, fileName: String) async {
        jobs[fileId] = SaveJob(phase: .preparing, fileName: fileName)
        let prepared = await driver.prepare(titleId: titleId, fileId: fileId, fileName: fileName)
        guard let request = prepared.request else {
            jobs[fileId] = SaveJob(phase: .failed, fileName: fileName, error: prepared.error ?? .unknown)
            return
        }
        jobs[fileId] = SaveJob(phase: .running, fileName: request.fileName)
        FileSaveService.shared.start(request, fileId: fileId)
        if #available(iOS 26.0, *) { SaveContinuedTasks.shared.begin(fileId: fileId, fileName: request.fileName) }
    }

    func cancel(fileId: Int64) {
        FileSaveService.shared.cancel(fileId: fileId)
        jobs[fileId] = nil
        if #available(iOS 26.0, *) { SaveContinuedTasks.shared.finish(fileId: fileId, outcome: .cancelled) }
    }

    func restore() async {
        for key in await FileSaveService.shared.running() where jobs[key.fileId] == nil {
            jobs[key.fileId] = SaveJob(phase: .running, fileName: key.fileName)
        }
    }

    func progress(_ key: SaveTaskKey, received: Int64, total: Int64) {
        jobs[key.fileId] = SaveJob(phase: .running, fileName: key.fileName, received: received, total: max(total, 0))
        if #available(iOS 26.0, *) { SaveContinuedTasks.shared.update(fileId: key.fileId, received: received, total: max(total, 0)) }
    }

    func finished(_ key: SaveTaskKey) {
        jobs[key.fileId] = SaveJob(phase: .done, fileName: key.fileName)
        if #available(iOS 26.0, *) { SaveContinuedTasks.shared.finish(fileId: key.fileId, outcome: .saved) }
    }

    func failed(_ key: SaveTaskKey, error: ErrorInfo) {
        jobs[key.fileId] = SaveJob(phase: .failed, fileName: key.fileName, error: error)
        if #available(iOS 26.0, *) { SaveContinuedTasks.shared.finish(fileId: key.fileId, outcome: .failed) }
    }

    func keepBackgroundCompletion(_ handler: @escaping () -> Void) {
        backgroundCompletion = handler
    }

    func backgroundEventsFinished() {
        backgroundCompletion?()
        backgroundCompletion = nil
    }
}

final class FileSaveService: NSObject, URLSessionDownloadDelegate, @unchecked Sendable {
    static let shared = FileSaveService()

    private static let identifier = "ch.orellbuehler.acolyte.save-files"

    private let lock = NSLock()
    private var created: URLSession?

    private var session: URLSession {
        lock.withLock {
            if let created { return created }
            let configuration = URLSessionConfiguration.background(withIdentifier: Self.identifier)
            configuration.sessionSendsLaunchEvents = true
            configuration.httpShouldSetCookies = false
            configuration.httpCookieAcceptPolicy = .never
            let made = URLSession(configuration: configuration, delegate: self, delegateQueue: nil)
            created = made
            return made
        }
    }

    func attach() {
        _ = session
    }

    func resetConnections() {
        let current = lock.withLock { created }
        guard let current else { return }
        current.getAllTasks { [weak self] tasks in
            guard tasks.isEmpty, let self else { return }
            self.lock.withLock {
                if self.created === current { self.created = nil }
            }
            current.finishTasksAndInvalidate()
        }
    }

    func start(_ request: SaveRequestInfo, fileId: Int64) {
        var urlRequest = URLRequest(url: request.url)
        for (name, value) in request.headers {
            urlRequest.setValue(value, forHTTPHeaderField: name)
        }
        let task = session.downloadTask(with: urlRequest)
        task.taskDescription = "\(fileId)\n\(request.fileName)"
        task.resume()
    }

    func cancel(fileId: Int64) {
        session.getAllTasks { tasks in
            for task in tasks where Self.key(task)?.fileId == fileId {
                task.cancel()
            }
        }
    }

    func running() async -> [SaveTaskKey] {
        await session.allTasks.compactMap { Self.key($0) }
    }

    private static func key(_ task: URLSessionTask) -> SaveTaskKey? {
        guard let text = task.taskDescription, let split = text.firstIndex(of: "\n"), let id = Int64(text[..<split]) else { return nil }
        return SaveTaskKey(fileId: id, fileName: String(text[text.index(after: split)...]))
    }

    private static func errorKind(_ code: URLError.Code?) -> ErrorKind {
        guard let code else { return .offline }
        if code == .timedOut { return .timeout }
        let certificate: [URLError.Code] = [
            .serverCertificateUntrusted, .serverCertificateHasBadDate, .serverCertificateHasUnknownRoot, .serverCertificateNotYetValid,
        ]
        return certificate.contains(code) ? .tls : .offline
    }

    private static func error(status: Int) -> ErrorInfo {
        let kind: ErrorKind
        switch status {
        case 401: kind = .unauthorized
        case 403: kind = .forbidden
        case 404: kind = .notFound
        case 429: kind = .rateLimited
        case 500...: kind = .server
        default: kind = .unknown
        }
        return ErrorInfo(kind: kind, status: status, message: "", retryAfter: nil)
    }

    func urlSession(
        _ session: URLSession,
        downloadTask: URLSessionDownloadTask,
        didWriteData bytesWritten: Int64,
        totalBytesWritten: Int64,
        totalBytesExpectedToWrite: Int64
    ) {
        guard let key = Self.key(downloadTask) else { return }
        Task { @MainActor in
            FileSaveStore.shared.progress(key, received: totalBytesWritten, total: totalBytesExpectedToWrite)
        }
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let key = Self.key(downloadTask) else { return }
        let http = downloadTask.response as? HTTPURLResponse
        if let http, let url = http.url {
            let cookies = ImageLoader.setCookies(http, url: url)
            Task { await SDKClient.shared.storeCookies(cookies, from: url) }
        }
        let status = http?.statusCode ?? 0
        guard (200...299).contains(status) else {
            let error = Self.error(status: status)
            Task { @MainActor in FileSaveStore.shared.failed(key, error: error) }
            return
        }
        let target = FileSaveStore.documents.appendingPathComponent(key.fileName)
        do {
            if FileManager.default.fileExists(atPath: target.path) { try FileManager.default.removeItem(at: target) }
            try FileManager.default.moveItem(at: location, to: target)
            Task { @MainActor in FileSaveStore.shared.finished(key) }
        } catch {
            Task { @MainActor in FileSaveStore.shared.failed(key, error: .unknown) }
        }
    }

    func urlSession(_ session: URLSession, didReceive challenge: URLAuthenticationChallenge) async -> (URLSession.AuthChallengeDisposition, URLCredential?) {
        let answer = ServerTrust.answer(challenge)
        return (answer.disposition, answer.credential)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: (any Error)?) {
        guard let error, let key = Self.key(task) else { return }
        let code = (error as? URLError)?.code
        if code == .cancelled { return }
        let info = ErrorInfo(kind: Self.errorKind(code), status: 0, message: "", retryAfter: nil)
        Task { @MainActor in FileSaveStore.shared.failed(key, error: info) }
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        Task { @MainActor in FileSaveStore.shared.backgroundEventsFinished() }
    }
}
