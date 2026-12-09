import SwiftUI

extension StoragePartID {
    var color: Color {
        switch self {
        case .metadata: Theme.tileHues[6]
        case .explore: Theme.tileHues[3]
        case .artwork: Theme.tileHues[9]
        case .history: Theme.tileHues[4]
        case .backups: Theme.tileHues[2]
        case .library: Theme.tileHues[0]
        case .other: Theme.textFaint
        }
    }
}

struct SettingsStorageView: View {
    @State private var store = SettingsStorageStore()
    @State private var clearing: StoragePartID?

    private var info: SettingsStorageInfo { store.info }

    private var clearingRow: StoragePartRowInfo? {
        guard let clearing else { return nil }
        return info.parts.first { $0.part == clearing }
    }

    var body: some View {
        Group {
            if !info.allowed {
                NotAllowedView()
            } else {
                StatusContent(load: info.load, isEmpty: false, reload: { await store.refresh() }) {
                    EmptyView()
                } content: {
                    list
                }
            }
        }
        .navigationTitle(L10n.tr("settings.page.storage"))
        .settingsControlsToast(store.toaster)
        .confirmationDialog(
            L10n.tr("settings.storage.clear"),
            isPresented: Binding(get: { clearing != nil }, set: { if !$0 { clearing = nil } }),
            titleVisibility: .visible,
            presenting: clearingRow
        ) { row in
            Button(L10n.tr("settings.storage.clear"), role: .destructive) { store.clear(row.part) }
        } message: { row in
            Text(SettingsStorageText.confirm(row))
        }
        .task { await store.watch() }
        .task { await store.load() }
    }

    private var list: some View {
        List {
            if info.busyNow {
                Section {
                    ProgressView()
                        .progressViewStyle(.linear)
                }
            }
            usageSection
            ForEach(info.parts) { row in
                partSection(row)
            }
            shrinkSection
        }
        .refreshable { await store.refresh() }
    }

    private var usageSection: some View {
        Section {
            StorageDonut(info: info)
                .frame(maxWidth: .infinity)
            ForEach(info.parts) { row in
                legendRow(row)
            }
            if info.diskFree >= 0 {
                Text(L10n.format("settings.storage.disk.free", LibraryText.bytes(info.diskFree)))
                    .font(.footnote)
                    .foregroundStyle(Theme.textMuted)
            }
        } header: {
            Text(L10n.tr("settings.storage.using"))
        }
    }

    private func legendRow(_ row: StoragePartRowInfo) -> some View {
        HStack(spacing: Theme.Spacing.small) {
            StorageDot(part: row.part)
            Text(SettingsStorageText.partLabel(row))
                .font(.subheadline)
                .foregroundStyle(Theme.text)
                .frame(maxWidth: .infinity, alignment: .leading)
            Text(row.percent + "%")
                .font(.footnote)
                .foregroundStyle(Theme.textMuted)
            Text(LibraryText.bytes(row.bytes))
                .font(.subheadline)
                .foregroundStyle(Theme.text)
        }
    }

    private func partSection(_ row: StoragePartRowInfo) -> some View {
        Section {
            HStack(spacing: Theme.Spacing.small) {
                StorageDot(part: row.part)
                Text(LibraryText.bytes(row.bytes))
                    .font(.headline)
                if row.items > 0 {
                    Text(L10n.plural("settings.storage.items", Int(clamping: row.items)))
                        .font(.footnote)
                        .foregroundStyle(Theme.textMuted)
                }
            }
            if let limit = row.limit {
                limitPicker(row, limit)
            }
            if row.clearable {
                rangePicker(row)
                clearButton(row)
            }
        } header: {
            Text(SettingsStorageText.partLabel(row))
                .textCase(nil)
        } footer: {
            if let about = SettingsStorageText.about(row.part) {
                Text(about)
            }
        }
    }

    private func limitPicker(_ row: StoragePartRowInfo, _ limit: StorageLimitID) -> some View {
        Picker(
            SettingsStorageText.limitLabel(limit),
            selection: Binding(get: { row.limitValue }, set: { store.setLimit(limit, $0) })
        ) {
            ForEach(row.limitChoices, id: \.self) { value in
                Text(SettingsStorageText.limit(limit, value)).tag(value)
            }
        }
        .disabled(info.busyNow)
    }

    private func rangePicker(_ row: StoragePartRowInfo) -> some View {
        Picker(
            L10n.tr("settings.storage.clear.what"),
            selection: Binding(get: { row.rangeDays }, set: { store.setRange(row.part, $0) })
        ) {
            ForEach(SettingsStorageText.ranges, id: \.self) { days in
                Text(SettingsStorageText.range(days)).tag(days)
            }
        }
        .disabled(info.busyNow)
    }

    private func clearButton(_ row: StoragePartRowInfo) -> some View {
        Button(role: .destructive) {
            clearing = row.part
        } label: {
            if info.busyPart == row.part {
                ProgressView()
            } else {
                Text(L10n.tr("settings.storage.clear"))
            }
        }
        .disabled(info.busyNow || !row.canClear)
    }

    private var shrinkSection: some View {
        Section {
            Text(LibraryText.bytes(info.reclaimable))
                .font(.headline)
            Button {
                store.shrink()
            } label: {
                if info.shrinking {
                    ProgressView()
                } else {
                    Text(L10n.tr("settings.storage.shrink"))
                }
            }
            .disabled(!info.canShrink)
        } header: {
            Text(L10n.tr("settings.storage.reclaim"))
        } footer: {
            Text(L10n.tr("settings.storage.reclaim.about"))
        }
    }
}

struct StorageDot: View {
    let part: StoragePartID

    var body: some View {
        Circle()
            .fill(part.color)
            .frame(width: 10, height: 10)
            .accessibilityHidden(true)
    }
}

struct StorageDonut: View {
    let info: SettingsStorageInfo

    private let width: CGFloat = 14
    private let gap = 1.5 / 360.0
    private let minSweep = 0.5 / 360.0

    private func sweepEnd(_ slice: StorageSliceInfo) -> Double {
        let sweep = max(slice.share - gap, minSweep)
        return min(1.0, slice.start + sweep)
    }

    var body: some View {
        let total = LibraryText.bytes(info.total)
        ZStack {
            Circle()
                .stroke(Theme.surfaceHigh, lineWidth: width)
            ForEach(info.slices) { slice in
                Circle()
                    .trim(from: slice.start, to: sweepEnd(slice))
                    .stroke(slice.part.color, style: StrokeStyle(lineWidth: width, lineCap: .butt))
                    .rotationEffect(.degrees(-90))
            }
            VStack(spacing: 2) {
                Text(total)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Theme.text)
                Text(L10n.tr("settings.storage.total"))
                    .font(.caption)
                    .foregroundStyle(Theme.textMuted)
            }
        }
        .padding(width / 2)
        .frame(width: 132, height: 132)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(L10n.format("settings.storage.chart.label", total))
    }
}
