import SwiftUI

struct SeasonNamesRow: View {
    let season: Int
    let names: [SeasonNameInfo]
    let store: ShowSeasonsStore
    @State private var editing = false
    @State private var rows: [SeasonNameInfo] = []

    var body: some View {
        Section {
            HStack(spacing: Theme.Spacing.small) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(L10n.tr("season.names.label")).font(.subheadline.weight(.semibold))
                    if !names.isEmpty && !editing {
                        Text(shown).font(.footnote).foregroundStyle(Theme.textMuted)
                    }
                }
                Spacer(minLength: 0)
                if !editing {
                    Button(L10n.tr("season.names.change")) { start() }
                }
            }
            if editing { form }
        }
        .buttonStyle(.borderless)
    }

    private var shown: String {
        names.map { name in
            guard let first = name.first else { return name.name }
            return L10n.format("season.names.from", name.name, first)
        }
        .joined(separator: " · ")
    }

    @ViewBuilder
    private var form: some View {
        ForEach(rows.indices, id: \.self) { index in
            HStack(spacing: Theme.Spacing.medium) {
                TextField(L10n.format("season.names.name", index + 1), text: $rows[index].name)
                    .autocorrectionDisabled()
                TextField(L10n.tr("season.names.first"), value: $rows[index].first, format: .number.grouping(.never))
                    .keyboardType(.numberPad)
                    .multilineTextAlignment(.trailing)
                    .frame(width: 110)
            }
        }
        Text(L10n.tr("season.names.hint")).font(.footnote).foregroundStyle(Theme.textMuted)
        if let problem { Text(problem).font(.footnote).foregroundStyle(Theme.failText) }
        HStack {
            Button(L10n.tr("common.cancel")) { editing = false }
            Spacer()
            Button(L10n.tr("title.save")) { save() }.fontWeight(.semibold)
        }
        .disabled(store.info.namesBusy)
    }

    private var problem: String? {
        switch store.info.namesProblem {
        case .bad: L10n.tr("season.names.bad")
        case .unsupported: L10n.format("common.needs.server", "1.4.20")
        case .failed: store.info.namesError?.localized
        case nil: nil
        }
    }

    private func start() {
        var values = Array(names.prefix(3))
        while values.count < 3 { values.append(SeasonNameInfo()) }
        rows = values
        store.driver.clearNamesProblem()
        editing = true
    }

    private func save() {
        let driver = store.driver
        let number = season
        let values = rows
        Task {
            if await driver.saveNames(number, values) { editing = false }
        }
    }
}
