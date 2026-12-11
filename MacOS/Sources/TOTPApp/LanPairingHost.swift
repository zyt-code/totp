import Foundation
import Network
import TOTPCore

/// 临时局域网 Host：校验配对码后下发加密信封，成功或超时后关闭。
@MainActor
final class LanPairingHost: ObservableObject {
    enum Phase: Equatable {
        case idle
        case listening
        case transferred
        case expired
        case failed(String)
    }

    @Published private(set) var phase: Phase = .idle
    @Published private(set) var pairingCode: String = ""
    @Published private(set) var qrURL: String = ""
    @Published private(set) var lanAddress: String = ""
    @Published private(set) var port: UInt16 = 0

    private var listener: NWListener?
    private var sessionId: String = ""
    private var envelopeJSON: String = ""
    private var timeoutTask: Task<Void, Never>?
    private let timeoutSeconds: UInt64 = 120

    func start(accounts: [AccountParams]) {
        stop()
        do {
            let backup = try exportBackupJson(accounts: accounts)
            let code = generatePairingCode()
            let envelope = try sealPairingPayload(code: code, plaintext: backup)
            let json = try pairingEnvelopeToJson(envelope: envelope)
            let session = UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
            guard let ip = Self.primaryLANAddress() else {
                phase = .failed("找不到局域网 IP，请确认已连接 Wi‑Fi 或有线网络。")
                return
            }

            let parameters = NWParameters.tcp
            parameters.allowLocalEndpointReuse = true
            let listener = try NWListener(using: parameters, on: .any)
            self.listener = listener
            self.pairingCode = code
            self.sessionId = session
            self.envelopeJSON = json
            self.lanAddress = ip

            listener.stateUpdateHandler = { [weak self] state in
                Task { @MainActor in
                    guard let self else { return }
                    switch state {
                    case .ready:
                        guard let port = listener.port?.rawValue else {
                            self.phase = .failed("无法绑定本地端口。")
                            self.stop()
                            return
                        }
                        self.port = port
                        self.qrURL = "totp-sync://\(ip):\(port)/\(session)?c=\(code)"
                        self.phase = .listening
                        self.scheduleTimeout()
                    case .failed(let error):
                        self.phase = .failed(error.localizedDescription)
                        self.stop()
                    default:
                        break
                    }
                }
            }

            listener.newConnectionHandler = { [weak self] connection in
                Task { @MainActor in
                    self?.handle(connection: connection)
                }
            }

            listener.start(queue: .global(qos: .userInitiated))
        } catch {
            phase = .failed(error.localizedDescription)
            stop()
        }
    }

    func cancel() {
        stop()
        phase = .idle
    }

    private func scheduleTimeout() {
        timeoutTask?.cancel()
        timeoutTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: timeoutSeconds * 1_000_000_000)
            guard !Task.isCancelled else { return }
            if case .listening = phase {
                phase = .expired
                stop()
            }
        }
    }

    private func handle(connection: NWConnection) {
        connection.start(queue: .global(qos: .userInitiated))
        receiveHTTP(on: connection, buffer: Data())
    }

    private func receiveHTTP(on connection: NWConnection, buffer: Data) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 64 * 1024) { [weak self] data, _, isComplete, error in
            Task { @MainActor in
                guard let self else {
                    connection.cancel()
                    return
                }
                if error != nil {
                    connection.cancel()
                    return
                }
                var next = buffer
                if let data, !data.isEmpty {
                    next.append(data)
                }
                if let request = String(data: next, encoding: .utf8),
                   request.contains("\r\n\r\n") || request.contains("\n\n") {
                    self.respond(to: request, on: connection)
                    return
                }
                if isComplete {
                    connection.cancel()
                    return
                }
                if next.count > 64 * 1024 {
                    self.send(status: 413, body: "too large", on: connection)
                    return
                }
                self.receiveHTTP(on: connection, buffer: next)
            }
        }
    }

    private func respond(to request: String, on connection: NWConnection) {
        let firstLine = request.split(whereSeparator: \.isNewline).first.map(String.init) ?? ""
        let parts = firstLine.split(separator: " ")
        guard parts.count >= 2, parts[0] == "GET" else {
            send(status: 405, body: "method not allowed", on: connection)
            return
        }
        let pathAndQuery = String(parts[1])
        let pathParts = pathAndQuery.split(separator: "?", maxSplits: 1).map(String.init)
        let path = pathParts.first ?? ""
        let query = pathParts.count > 1 ? pathParts[1] : ""
        let expectedPrefix = "/v1/\(sessionId)"
        guard path == expectedPrefix || path == expectedPrefix + "/" else {
            send(status: 404, body: "not found", on: connection)
            return
        }
        let code = Self.queryValue(query, key: "c") ?? ""
        guard code == pairingCode else {
            send(status: 401, body: "unauthorized", on: connection)
            return
        }
        send(status: 200, body: envelopeJSON, contentType: "application/json", on: connection) { [weak self] in
            Task { @MainActor in
                self?.phase = .transferred
                self?.stop()
            }
        }
    }

    private func send(
        status: Int,
        body: String,
        contentType: String = "text/plain",
        on connection: NWConnection,
        completion: (@Sendable () -> Void)? = nil
    ) {
        let reason: String = switch status {
        case 200: "OK"
        case 401: "Unauthorized"
        case 404: "Not Found"
        case 405: "Method Not Allowed"
        case 413: "Payload Too Large"
        default: "Error"
        }
        let payload = Data(body.utf8)
        var response = "HTTP/1.1 \(status) \(reason)\r\n"
        response += "Content-Type: \(contentType); charset=utf-8\r\n"
        response += "Content-Length: \(payload.count)\r\n"
        response += "Connection: close\r\n\r\n"
        var data = Data(response.utf8)
        data.append(payload)
        connection.send(content: data, completion: .contentProcessed { _ in
            connection.cancel()
            completion?()
        })
    }

    private func stop() {
        timeoutTask?.cancel()
        timeoutTask = nil
        listener?.cancel()
        listener = nil
    }

    private static func queryValue(_ query: String, key: String) -> String? {
        for pair in query.split(separator: "&") {
            let kv = pair.split(separator: "=", maxSplits: 1).map(String.init)
            if kv.count == 2, kv[0] == key {
                return kv[1].removingPercentEncoding ?? kv[1]
            }
        }
        return nil
    }

    /// 取首个非回环 IPv4 地址，优先 en0/en1。
    static func primaryLANAddress() -> String? {
        var address: String?
        var preferred: String?
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let first = ifaddr else { return nil }
        defer { freeifaddrs(first) }
        var ptr: UnsafeMutablePointer<ifaddrs>? = first
        while let current = ptr {
            defer { ptr = current.pointee.ifa_next }
            let flags = Int32(current.pointee.ifa_flags)
            guard flags & IFF_UP != 0, flags & IFF_LOOPBACK == 0 else { continue }
            guard let sa = current.pointee.ifa_addr, sa.pointee.sa_family == UInt8(AF_INET) else { continue }
            var hostname = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            let result = getnameinfo(
                sa,
                socklen_t(sa.pointee.sa_len),
                &hostname,
                socklen_t(hostname.count),
                nil,
                0,
                NI_NUMERICHOST
            )
            guard result == 0 else { continue }
            let ip = String(decoding: hostname.prefix { $0 != 0 }.map(UInt8.init), as: UTF8.self)
            let name = String(cString: current.pointee.ifa_name)
            if name.hasPrefix("en") {
                preferred = ip
                break
            }
            if address == nil {
                address = ip
            }
        }
        return preferred ?? address
    }
}
