import Foundation
import Observation

@MainActor
@Observable
final class LibraryStore {
    private(set) var info: LibraryInfo = .initial

    private let kind: LibraryKindID?

    @ObservationIgnored private var cachedDriver: LibraryDriver?
    @ObservationIgnored private var cachedReauth: ReauthStore?
    @ObservationIgnored private var searchTask: Task<Void, Never>?

    init(kind: LibraryKindID?) {
        self.kind = kind
    }

    private var driver: LibraryDriver {
        if let cachedDriver { return cachedDriver }
        let made = SDKClient.shared.makeLibrary(kind: kind)
        cachedDriver = made
        return made
    }

    var reauth: ReauthStore {
        if let cachedReauth { return cachedReauth }
        let made = ReauthStore(driver: driver.reauth)
        cachedReauth = made
        return made
    }

    func watch() async {
        await driver.watch { [weak self] value in
            self?.info = value
        }
    }

    func load() async {
        await driver.load()
    }

    func refresh() async {
        await driver.refresh()
    }

    func followLive() async {
        await driver.followLive()
    }

    func setKind(_ kind: LibraryKindID) {
        driver.setKind(kind)
    }

    func search(_ text: String) {
        searchTask?.cancel()
        let driver = self.driver
        searchTask = Task { await driver.search(text) }
    }

    func setLayout(_ layout: LibraryLayoutID) {
        let driver = self.driver
        Task { await driver.setLayout(layout) }
    }

    func setSort(_ sort: LibrarySortID) {
        driver.setSort(sort)
    }

    func setDescending(_ descending: Bool) {
        driver.setDescending(descending)
    }

    func setStatus(_ id: String) {
        driver.setStatus(id)
    }

    func toggleKept(_ id: String) {
        driver.toggleKept(id)
    }

    func setAsker(_ id: String) {
        driver.setAsker(id)
    }

    func setSeries(_ id: Int64) {
        driver.setSeries(id)
    }

    func setCodec(_ id: String) {
        driver.setCodec(id)
    }

    func toggleSubtitles() {
        driver.toggleSubtitles()
    }

    func toggleWatched() {
        driver.toggleWatched()
    }

    func setFolder(_ id: Int64) {
        driver.setFolder(id)
    }

    func setResolution(_ id: Int) {
        driver.setResolution(id)
    }

    func toggleCopies() {
        driver.toggleCopies()
    }

    func setGrouped(_ grouped: Bool) {
        driver.setGrouped(grouped)
    }

    func setMissingMode(_ mode: MissingModeID) {
        let driver = self.driver
        Task { await driver.setMissingMode(mode) }
    }

    func setKeepComplete(_ group: Int64, _ on: Bool) {
        let driver = self.driver
        Task { await driver.setKeepComplete(group, on) }
    }

    func addMissing(_ group: Int64) -> AddTitleStore? {
        guard let added = driver.addMissing(group) else { return nil }
        return AddTitleStore(driver: added)
    }

    func removeChip(_ filter: ActiveFilterID) {
        driver.removeChip(filter)
    }

    func clearFilters() {
        driver.clearFilters()
    }

    func saveFilter(_ name: String) {
        driver.saveFilter(name)
    }

    func applySavedFilter(_ name: String) {
        driver.applySavedFilter(name)
    }

    func deleteSavedFilter(_ name: String) {
        driver.deleteSavedFilter(name)
    }

    func startSelecting() {
        let driver = self.driver
        Task { await driver.startSelecting() }
    }

    func startSelecting(with id: Int64) {
        let driver = self.driver
        Task { await driver.startSelecting() }
        driver.toggle(id)
    }

    func stopSelecting() {
        driver.stopSelecting()
    }

    func toggle(_ id: Int64) {
        driver.toggle(id)
    }

    func selectAll() {
        driver.selectAll()
    }

    func selectNone() {
        driver.selectNone()
    }

    func dismissNotice(_ seq: Int) {
        driver.dismissNotice(seq)
    }

    func keepSelected(_ on: Bool) {
        let driver = self.driver
        Task { await driver.keepSelected(on) }
    }

    func setRules(_ id: Int64) {
        let driver = self.driver
        Task { await driver.setRules(id) }
    }

    func setAudio(_ text: String) {
        let driver = self.driver
        Task { await driver.setAudio(text) }
    }

    func searchSelected() {
        let driver = self.driver
        Task { await driver.searchSelected() }
    }

    func refreshSelected() {
        let driver = self.driver
        Task { await driver.refreshSelected() }
    }

    func moveSelected(_ folderId: Int64) {
        let driver = self.driver
        Task { await driver.moveSelected(folderId) }
    }

    func reviewRemove() {
        let driver = self.driver
        Task { await driver.reviewRemove() }
    }

    func setRemoveFiles(_ on: Bool) {
        let driver = self.driver
        Task { await driver.setRemoveFiles(on) }
    }

    func setRemoveNeverAdd(_ on: Bool) {
        driver.setRemoveNeverAdd(on)
    }

    func cancelRemove() {
        driver.cancelRemove()
    }

    func applyRemove() {
        let driver = self.driver
        Task { await driver.applyRemove() }
    }

    func reviewRelink() {
        let driver = self.driver
        Task { await driver.reviewRelink() }
    }

    func toggleRelink(_ key: String) {
        driver.toggleRelink(key)
    }

    func chooseRelink(_ key: String, _ folder: String) {
        driver.chooseRelink(key, folder)
    }

    func cancelRelink() {
        driver.cancelRelink()
    }

    func applyRelink() {
        let driver = self.driver
        Task { await driver.applyRelink() }
    }

    func reviewCopies() {
        let driver = self.driver
        Task { await driver.reviewCopies() }
    }

    func cancelCopies() {
        driver.cancelCopies()
    }

    func startCopies() {
        let driver = self.driver
        Task { await driver.startCopies() }
    }

    func searchAllMissing() {
        let driver = self.driver
        Task { await driver.searchAllMissing() }
    }

    func searchSubtitles() {
        let driver = self.driver
        Task { await driver.searchSubtitles() }
    }

    func searchAllBetter() {
        let driver = self.driver
        Task { await driver.searchAllBetter() }
    }

    func loadTagOptions() async {
        await driver.loadTagOptions()
    }

    func retagSelected(_ mode: LibraryTagsModeID, _ tags: [String]) {
        let driver = self.driver
        Task { await driver.retagSelected(mode, tags) }
    }
}
