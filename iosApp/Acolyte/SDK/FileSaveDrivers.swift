@preconcurrency import shared
import Foundation

struct SaveRequestInfo: Hashable, Sendable {
    let url: URL
    let headers: [String: String]
    let fileName: String
}

struct SavePreparationInfo: Hashable, Sendable {
    let request: SaveRequestInfo?
    let error: ErrorInfo?
}

final class FileSaveDriver: @unchecked Sendable {
    private let saver: FileSaver

    init(saver: FileSaver) {
        self.saver = saver
    }

    func prepare(titleId: Int64, fileId: Int64, fileName: String) async -> SavePreparationInfo {
        do {
            let result = try await saver.prepare(titleId: titleId, fileId: fileId, fileName: fileName)
            if let request = result.request, let url = URL(string: request.url) {
                return SavePreparationInfo(request: SaveRequestInfo(url: url, headers: request.headers, fileName: request.fileName), error: nil)
            }
            return SavePreparationInfo(request: nil, error: Mapping.error(result.error) ?? .unknown)
        } catch {
            return SavePreparationInfo(request: nil, error: .unknown)
        }
    }

    func saveName(_ raw: String) -> String {
        SaveNames.shared.choose(raw: raw)
    }
}
