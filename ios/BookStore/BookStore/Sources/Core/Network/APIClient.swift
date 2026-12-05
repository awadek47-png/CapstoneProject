import Foundation

// MARK: - APIClient: async/await URLSession networking layer
// Base URL is configurable; defaults to localhost:8080/api/v1
actor APIClient {
    static let shared = APIClient()

    private let baseURL: URL
    private let session: URLSession
    private let decoder: JSONDecoder

    // Allow injection for tests
    init(baseURL: URL = URL(string: "http://localhost:8080/api/v1")!,
         session: URLSession = .shared) {
        self.baseURL = baseURL
        self.session = session
        let d = JSONDecoder()
        d.dateDecodingStrategy = .iso8601
        self.decoder = d
    }

    // MARK: Core request method
    func request<T: Decodable>(
        _ path: String,
        method: String = "GET",
        body: Encodable? = nil,
        headers: [String: String] = [:],
        token: String? = nil
    ) async throws -> T {
        let url = buildURL(path)
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("application/json", forHTTPHeaderField: "Accept")

        if let token = token {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }

        if let body = body {
            req.httpBody = try JSONEncoder().encode(body)
        }

        let (data, response) = try await session.data(for: req)

        guard let http = response as? HTTPURLResponse else { throw APIError.unknown }

        if http.statusCode == 401 { throw APIError.unauthorized }

        if !(200...299).contains(http.statusCode) {
            if let err = try? decoder.decode(APIErrorResponse.self, from: data) {
                if err.code == "GUEST_NOT_ALLOWED" { throw APIError.guestNotAllowed }
                throw APIError.httpError(statusCode: http.statusCode, response: err)
            }
            throw APIError.httpError(statusCode: http.statusCode,
                response: APIErrorResponse(code: "UNKNOWN", message: "HTTP \(http.statusCode)", details: [], traceId: nil))
        }

        // 204 No Content – return empty if T is Void-equivalent
        if http.statusCode == 204, let empty = EmptyResponse() as? T {
            return empty
        }

        do {
            return try decoder.decode(T.self, from: data)
        } catch {
            throw APIError.decoding(error)
        }
    }

    // Convenience: no response body needed (204 / fire-and-forget)
    func requestVoid(
        _ path: String,
        method: String = "POST",
        body: Encodable? = nil,
        headers: [String: String] = [:],
        token: String? = nil
    ) async throws {
        let url = buildURL(path)
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let token = token { req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
        if let body = body { req.httpBody = try JSONEncoder().encode(body) }

        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else { throw APIError.unknown }
        if http.statusCode == 401 { throw APIError.unauthorized }
        if !(200...299).contains(http.statusCode) {
            if let err = try? JSONDecoder().decode(APIErrorResponse.self, from: data) {
                throw APIError.httpError(statusCode: http.statusCode, response: err)
            }
            throw APIError.httpError(statusCode: http.statusCode,
                response: APIErrorResponse(code: "UNKNOWN", message: "HTTP \(http.statusCode)", details: [], traceId: nil))
        }
    }

    // MARK: URL building – handles both plain paths and paths with query strings
    // appendingPathComponent percent-encodes '?' so we use URLComponents instead.
    private func buildURL(_ path: String) -> URL {
        let clean = path.hasPrefix("/") ? String(path.dropFirst()) : path
        // If the path contains '?', split and use URLComponents to avoid encoding
        if clean.contains("?") {
            let parts = clean.split(separator: "?", maxSplits: 1)
            var comps = URLComponents(url: baseURL.appendingPathComponent(String(parts[0])), resolvingAgainstBaseURL: false)!
            comps.percentEncodedQuery = parts.count > 1 ? String(parts[1]) : nil
            return comps.url ?? baseURL
        }
        return baseURL.appendingPathComponent(clean)
    }

    // MARK: URL helper with query params – returns a path+query string consumed by request()
    func url(_ path: String, query: [String: String?] = [:]) -> String {
        let items = query.compactMap { k, v -> URLQueryItem? in
            guard let v = v else { return nil }
            return URLQueryItem(name: k, value: v)
        }
        guard !items.isEmpty else { return path }
        // Encode query items and append to path as a plain string (buildURL handles the split)
        let qs = items.map { "\($0.name)=\($0.value ?? "")" }.joined(separator: "&")
        return "\(path)?\(qs)"
    }
}

// Sentinel for 204 decoding
struct EmptyResponse: Decodable {}
