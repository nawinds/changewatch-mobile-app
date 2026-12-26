import Security
import Shared
import SwiftUI
import UIKit

private final class KeychainSessionStorage: NSObject, SessionStorage {
    private var item: [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Bundle.main.bundleIdentifier ?? "ru.nawinds.changewatch",
            kSecAttrAccount as String: "changewatch-session"
        ]
    }

    func read() -> String? {
        var query = item
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    func write(value: String?) -> Bool {
        guard let value else {
            let status = SecItemDelete(item as CFDictionary)
            return status == errSecSuccess || status == errSecItemNotFound
        }
        let data = Data(value.utf8)
        let attributes: [String: Any] = [kSecValueData as String: data]
        let status = SecItemUpdate(item as CFDictionary, attributes as CFDictionary)
        if status != errSecItemNotFound { return status == errSecSuccess }
        var query = item
        query[kSecValueData as String] = data
        query[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        return SecItemAdd(query as CFDictionary, nil) == errSecSuccess
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(storage: KeychainSessionStorage())
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    @AppStorage("changewatch.theme") private var theme = "SYSTEM"

    private var colorScheme: ColorScheme? {
        switch theme {
        case "LIGHT": .light
        case "DARK": .dark
        default: nil
        }
    }

    var body: some View {
        ComposeView()
            .ignoresSafeArea(.container)
            .preferredColorScheme(colorScheme)
    }
}
