import SwiftUI
import AVFoundation
import TimelyShared

/// A focus session on one block.
///
/// Contextual rather than a tab, matching Android: a timer that is not attached to anything you
/// planned is a stopwatch, and the app already has a plan to attach it to. The minutes it logs go
/// into `actualMinutesSpent`, which is what feeds the learned durations.
struct FocusView: View {
    @EnvironmentObject private var model: PlannerModel
    @Environment(\.dismiss) private var dismiss

    let task: TaskBlockEntity

    @State private var remaining: Int = 0
    @State private var total: Int = 0
    @State private var running = false
    @State private var soundOn = false
    @State private var ticker: Task<Void, Never>?
    @State private var noise = FocusAudio()

    var body: some View {
        VStack(spacing: 28) {
            Spacer()

            TimmyPortrait(mood: .working, size: 120)

            VStack(spacing: 6) {
                Text(task.title)
                    .font(.title3.weight(.semibold))
                    .multilineTextAlignment(.center)
                Text(task.category)
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            ZStack {
                Circle()
                    .stroke(Color(.tertiarySystemFill), lineWidth: 12)
                Circle()
                    .trim(from: 0, to: total == 0 ? 0 : CGFloat(remaining) / CGFloat(total))
                    .stroke(Color.accentColor, style: StrokeStyle(lineWidth: 12, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                    .animation(.linear(duration: 0.3), value: remaining)
                Text(clock)
                    .font(.system(size: 44, weight: .bold, design: .rounded))
                    .monospacedDigit()
            }
            .frame(width: 240, height: 240)

            HStack(spacing: 20) {
                Button {
                    running.toggle()
                    running ? startTicking() : stopTicking()
                } label: {
                    Label(running ? "Pause" : "Start", systemImage: running ? "pause.fill" : "play.fill")
                        .frame(width: 120)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)

                Button {
                    soundOn.toggle()
                    soundOn ? noise.start() : noise.stop()
                } label: {
                    Image(systemName: soundOn ? "speaker.wave.2.fill" : "speaker.slash.fill")
                }
                .buttonStyle(.bordered)
                .controlSize(.large)
            }

            Spacer()

            Button("Finish and log the time") {
                Task { await finish() }
            }
            .buttonStyle(.bordered)

            Button("Close", role: .cancel) {
                stopTicking()
                noise.stop()
                dismiss()
            }
            .padding(.bottom, 12)
        }
        .padding(24)
        .onAppear {
            total = Int(model.settings?.defaultFocusMinutes ?? 25) * 60
            remaining = total
        }
        .onDisappear {
            stopTicking()
            noise.stop()
        }
    }

    private var clock: String {
        String(format: "%02d:%02d", remaining / 60, remaining % 60)
    }

    private func startTicking() {
        ticker?.cancel()
        ticker = Task {
            while !Task.isCancelled && remaining > 0 {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                guard !Task.isCancelled else { return }
                await MainActor.run { remaining -= 1 }
            }
            if remaining <= 0 { await finish() }
        }
    }

    private func stopTicking() {
        ticker?.cancel()
        ticker = nil
    }

    /// Logs whatever was actually spent, not the length of the session that was set.
    ///
    /// A session abandoned after eight minutes logs eight. Rounding it up to the full pomodoro
    /// would corrupt the one honest input the duration learner has.
    private func finish() async {
        stopTicking()
        noise.stop()
        let spent = Int32(max(0, (total - remaining) / 60))
        guard spent > 0 else {
            dismiss()
            return
        }
        await model.logFocusMinutes(task: task, minutes: spent)
        dismiss()
    }
}

/// Pink-ish noise, generated rather than shipped as an audio file.
///
/// The Android app synthesises this too. A few megabytes of looping rain in the bundle to do what
/// a filter does in twenty lines is a poor trade, and a loop that is short enough to bundle is
/// short enough to notice repeating.
private final class FocusAudio {

    private var engine: AVAudioEngine?

    func start() {
        stop()
        let engine = AVAudioEngine()
        let format = engine.outputNode.inputFormat(forBus: 0)

        // A simple one-pole low-pass over white noise. Not true pink noise, but the point is
        // something to sit behind thinking rather than a spectrum analyser being satisfied.
        var previous: Float = 0
        let source = AVAudioSourceNode { _, _, frameCount, audioBufferList in
            let buffers = UnsafeMutableAudioBufferListPointer(audioBufferList)
            for frame in 0..<Int(frameCount) {
                let white = Float.random(in: -0.35...0.35)
                previous = previous * 0.96 + white * 0.04
                for buffer in buffers {
                    let pointer = UnsafeMutableBufferPointer<Float>(buffer)
                    pointer[frame] = previous * 4
                }
            }
            return noErr
        }

        engine.attach(source)
        engine.connect(source, to: engine.mainMixerNode, format: format)
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default, options: [.mixWithOthers])
        try? AVAudioSession.sharedInstance().setActive(true)
        try? engine.start()
        self.engine = engine
    }

    func stop() {
        engine?.stop()
        engine = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}
