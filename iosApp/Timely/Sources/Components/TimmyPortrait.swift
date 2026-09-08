import SwiftUI
import TimelyShared

/// The companion's face.
///
/// One pose for now. The rest of the set is still being drawn, and the honest thing to do until it
/// arrives is show the same picture for every mood rather than approximate the missing ones by
/// tinting or rotating this one — a hamster tinted red is not an angry hamster, it is a bug that
/// looks deliberate.
///
/// The mood still reaches this view, and is still what the line underneath is written from, so
/// when the other poses land the only change is the mapping in `imageName`.
struct TimmyPortrait: View {
    let mood: HamsterMood
    var size: CGFloat = 96

    var body: some View {
        Image(imageName)
            .resizable()
            .scaledToFit()
            .frame(width: size, height: size)
            .accessibilityLabel(accessibilityDescription)
    }

    private var imageName: String {
        // Every mood, deliberately, until the rest of the artwork exists.
        switch mood {
        default: return "TimmyNeutral"
        }
    }

    /// What a screen reader says. Derived from the mood even though the picture does not change
    /// yet, because the mood is real information and withholding it from VoiceOver would make the
    /// app less usable, not more honest.
    private var accessibilityDescription: String {
        switch mood {
        case .flowHappy: return "Your companion, content"
        case .working: return "Your companion, focused"
        case .hungry: return "Your companion, hungry"
        case .angryOverdue: return "Your companion, cross about an overdue block"
        case .anxiousOverlap: return "Your companion, anxious about overlapping blocks"
        case .resting: return "Your companion, resting"
        default: return "Your companion"
        }
    }
}
