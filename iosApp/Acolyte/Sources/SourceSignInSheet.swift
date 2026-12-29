import SwiftUI

struct SourceSignInSheet: View {
    let prompt: SourceSignInInfo
    let store: SourcesStore
    @State private var answer = ""
    @State private var code = ""

    var body: some View {
        NavigationStack {
            Form {
                if let error = prompt.error {
                    Section { Text(error.sourceText).foregroundStyle(Theme.failText) }
                }
                if !prompt.failed.isEmpty {
                    Section { Text(prompt.failed).foregroundStyle(Theme.failText) }
                }
                if let picture = prompt.picture {
                    Section {
                        if let image = UIImage(data: picture) {
                            Image(uiImage: image)
                                .resizable()
                                .scaledToFit()
                                .frame(maxWidth: .infinity, minHeight: 72, maxHeight: 200)
                                .padding(Theme.Spacing.small)
                                .background(Color.white)
                                .accessibilityLabel(L10n.tr("acq.src.sign.in.picture"))
                        }
                        TextField(L10n.tr("acq.src.sign.in.answer"), text: $answer)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }
                }
                if prompt.asksCode {
                    Section {
                        TextField(L10n.tr("acq.src.sign.in.code"), text: $code)
                            .textContentType(.oneTimeCode)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    } footer: {
                        Text(L10n.tr("acq.src.sign.in.code.hint"))
                    }
                }
            }
            .navigationTitle(L10n.format("acq.src.sign.in.title", prompt.name))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("acq.src.cancel")) { store.closeSignIn() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    if prompt.busy {
                        ProgressView()
                    } else {
                        Button(L10n.tr(prompt.isOver ? "acq.src.retry" : "acq.src.sign.in.go")) { store.answerSignIn(answer, code) }
                            .disabled(prompt.picture != nil && answer.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
            }
        }
        .onChange(of: prompt.step) { _, _ in
            answer = ""
            code = ""
        }
    }
}
