import AppKit
import CoreImage
import SwiftUI

struct LanSendView: View {
    @ObservedObject var host: LanPairingHost
    var onClose: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("发送到手机")
                .font(.title2.weight(.semibold))
            Text("用 Android 端「从电脑接收」扫描下方二维码。两端需在同一局域网；传完或超时后会自动关闭。")
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)

            switch host.phase {
            case .idle:
                ProgressView("准备中…")
            case .listening:
                listeningContent
            case .transferred:
                Label("已发送，可以关闭此窗口。", systemImage: "checkmark.circle.fill")
                    .foregroundStyle(.green)
            case .expired:
                Label("会话已超时，请重新开始。", systemImage: "clock")
                    .foregroundStyle(.orange)
            case .failed(let message):
                Label(message, systemImage: "exclamationmark.triangle.fill")
                    .foregroundStyle(.red)
                    .fixedSize(horizontal: false, vertical: true)
            }

            HStack {
                Spacer()
                Button(host.phase == .transferred ? "完成" : "取消") {
                    host.cancel()
                    onClose()
                }
                .keyboardShortcut(.cancelAction)
            }
        }
        .padding(20)
        .frame(width: 420)
    }

    @ViewBuilder
    private var listeningContent: some View {
        HStack(alignment: .top, spacing: 20) {
            if let image = Self.qrImage(from: host.qrURL) {
                Image(nsImage: image)
                    .interpolation(.none)
                    .resizable()
                    .frame(width: 180, height: 180)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }
            VStack(alignment: .leading, spacing: 10) {
                Text("配对码")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Text(host.pairingCode)
                    .font(.system(size: 32, weight: .semibold, design: .monospaced))
                    .textSelection(.enabled)
                Text("\(host.lanAddress):\(host.port)")
                    .font(.caption.monospaced())
                    .foregroundStyle(.secondary)
                    .textSelection(.enabled)
                Text("约 2 分钟内有效")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private static func qrImage(from string: String) -> NSImage? {
        guard !string.isEmpty,
              let data = string.data(using: .utf8),
              let filter = CIFilter(name: "CIQRCodeGenerator") else { return nil }
        filter.setValue(data, forKey: "inputMessage")
        filter.setValue("M", forKey: "inputCorrectionLevel")
        guard let output = filter.outputImage else { return nil }
        let scaled = output.transformed(by: CGAffineTransform(scaleX: 10, y: 10))
        let rep = NSCIImageRep(ciImage: scaled)
        let image = NSImage(size: rep.size)
        image.addRepresentation(rep)
        return image
    }
}
