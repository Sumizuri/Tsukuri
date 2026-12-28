import SwiftUI
import TsukuriShared

@main
struct TsukuriApp: App {
    var body: some Scene {
        WindowGroup {
            Screen().ignoresSafeArea()
        }
    }
}

// The whole app is drawn by the shared Kotlin code.
struct Screen: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController { TsukuriPhoneKt.tsukuriPhone() }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
