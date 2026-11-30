import BackgroundTasks
import Foundation

@available(iOS 26.0, *)
final class SaveTaskHandle: @unchecked Sendable {
    let task: BGContinuedProcessingTask

    init(_ task: BGContinuedProcessingTask) {
        self.task = task
    }
}

@available(iOS 26.0, *)
@MainActor
final class SaveContinuedTasks {
    static let shared = SaveContinuedTasks()

    enum Outcome {
        case saved
        case failed
        case cancelled
    }

    private struct Entry {
        let identifier: String
        let fileName: String
        var received: Int64 = 0
        var total: Int64 = 0
        var handle: SaveTaskHandle?
        var subtitle = ""
    }

    private var entries: [Int64: Entry] = [:]

    nonisolated private static let prefix = "ch.orellbuehler.acolyte.save"

    nonisolated private static func register(identifier: String, fileId: Int64) -> Bool {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: identifier, using: nil) { task in
            guard let task = task as? BGContinuedProcessingTask else { return }
            task.expirationHandler = {
                Task { @MainActor in SaveContinuedTasks.shared.expired(fileId: fileId, identifier: identifier) }
            }
            let handle = SaveTaskHandle(task)
            Task { @MainActor in SaveContinuedTasks.shared.attach(handle, fileId: fileId, identifier: identifier) }
        }
    }

    func begin(fileId: Int64, fileName: String) {
        finish(fileId: fileId, outcome: .cancelled)
        let identifier = "\(Self.prefix).\(UUID().uuidString)"
        guard Self.register(identifier: identifier, fileId: fileId) else { return }
        entries[fileId] = Entry(identifier: identifier, fileName: fileName)
        let request = BGContinuedProcessingTaskRequest(
            identifier: identifier,
            title: fileName,
            subtitle: L10n.tr("title.save.starting")
        )
        do {
            try BGTaskScheduler.shared.submit(request)
        } catch {
            entries[fileId] = nil
        }
    }

    func update(fileId: Int64, received: Int64, total: Int64) {
        guard var entry = entries[fileId] else { return }
        entry.received = received
        entry.total = total
        entries[fileId] = entry
        apply(fileId)
    }

    func finish(fileId: Int64, outcome: Outcome) {
        guard let entry = entries.removeValue(forKey: fileId) else { return }
        guard let task = entry.handle?.task else {
            BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: entry.identifier)
            return
        }
        switch outcome {
        case .saved:
            task.progress.completedUnitCount = task.progress.totalUnitCount
            task.updateTitle(entry.fileName, subtitle: L10n.tr("title.save.activity.saved"))
        case .failed:
            task.updateTitle(entry.fileName, subtitle: L10n.tr("title.save.activity.failed"))
        case .cancelled:
            break
        }
        task.setTaskCompleted(success: outcome == .saved)
    }

    private func attach(_ handle: SaveTaskHandle, fileId: Int64, identifier: String) {
        guard var entry = entries[fileId], entry.identifier == identifier else {
            handle.task.setTaskCompleted(success: false)
            return
        }
        entry.handle = handle
        entries[fileId] = entry
        apply(fileId)
    }

    private func expired(fileId: Int64, identifier: String) {
        guard let entry = entries[fileId], entry.identifier == identifier else { return }
        entries[fileId] = nil
        entry.handle?.task.setTaskCompleted(success: false)
        FileSaveStore.shared.cancel(fileId: fileId)
    }

    private func apply(_ fileId: Int64) {
        guard var entry = entries[fileId], let task = entry.handle?.task else { return }
        let total = max(entry.total, entry.received + 1)
        task.progress.totalUnitCount = total
        task.progress.completedUnitCount = entry.received
        let received = ByteCountFormatter.string(fromByteCount: entry.received, countStyle: .file)
        let subtitle = entry.total > 0
            ? L10n.format("title.save.progress", received, ByteCountFormatter.string(fromByteCount: entry.total, countStyle: .file))
            : received
        guard subtitle != entry.subtitle else { return }
        entry.subtitle = subtitle
        entries[fileId] = entry
        task.updateTitle(entry.fileName, subtitle: subtitle)
    }
}
