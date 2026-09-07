import Foundation
import Combine
import TimelyShared

/// Turning a Combine publisher into something Kotlin can collect, and back again.
///
/// `PlannerStore` is declared in Kotlin and returns `Flow`, so a Swift implementation has to hand
/// back a real Flow rather than a publisher. This is the seam where that happens. It is a small
/// amount of unpleasantness in exactly one place, which is much better than the alternative of
/// declaring the store in Swift and losing the shared rules that read from it.
extension Publisher where Failure == Never {

    func asKotlinFlow() -> Kotlinx_coroutines_coreFlow {
        PublisherFlow(publisher: self.eraseToAnyPublisher())
    }
}

/// A Kotlin `Flow` backed by a Combine publisher.
///
/// Collection suspends until the collector's job is cancelled, mirroring what a real Flow does —
/// a Flow that completed after its first value would make every `collect` in the shared module
/// return early, and the app would simply stop updating.
private final class PublisherFlow<Output>: NSObject, Kotlinx_coroutines_coreFlow {

    private let publisher: AnyPublisher<Output, Never>

    init(publisher: AnyPublisher<Output, Never>) {
        self.publisher = publisher
    }

    func collect(collector: Kotlinx_coroutines_coreFlowCollector) async throws {
        var cancellable: AnyCancellable?
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
                cancellable = publisher.sink { value in
                    Task { try? await collector.emit(value: value) }
                }
                // Deliberately never resumed on a value: the continuation ends when the
                // surrounding task is cancelled, which is what keeps the flow open.
                _ = continuation
            }
        } onCancel: {
            cancellable?.cancel()
        }
    }
}

/// Reading a Kotlin `Flow` from Swift, for the few places the shared module hands one back.
func collectFlow<T>(_ flow: Kotlinx_coroutines_coreFlow, onEach: @escaping (T) -> Void) -> Task<Void, Never> {
    Task {
        let collector = Collector<T>(onEach: onEach)
        try? await flow.collect(collector: collector)
    }
}

private final class Collector<T>: NSObject, Kotlinx_coroutines_coreFlowCollector {
    private let onEach: (T) -> Void
    init(onEach: @escaping (T) -> Void) { self.onEach = onEach }

    func emit(value: Any?) async throws {
        if let typed = value as? T { await MainActor.run { self.onEach(typed) } }
    }
}
