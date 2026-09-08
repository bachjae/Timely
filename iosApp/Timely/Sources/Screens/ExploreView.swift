import SwiftUI
import TimelyShared

/// Things you want to do regularly, and what to fill a gap with.
///
/// The habit half is the same idea as Android's: a habit is not a block, it is a wish for a
/// number of blocks a week, and Auto-Schedule places them. The catalogue half exists because the
/// hardest part of an empty evening is not scheduling it, it is thinking of something.
struct ExploreView: View {
    @EnvironmentObject private var model: PlannerModel

    private struct Idea: Identifiable {
        let id = UUID()
        let title: String
        let category: String
        let minutes: Int32
        let icon: String
    }

    /// Deliberately ordinary. An "explore" screen full of aspirational nonsense is one nobody
    /// taps twice; these are things people actually do on a free evening.
    private let ideas: [Idea] = [
        Idea(title: "Walk, no destination", category: "Health", minutes: 30, icon: "figure.walk"),
        Idea(title: "Cook something properly", category: "Home", minutes: 60, icon: "fork.knife"),
        Idea(title: "Ring someone", category: "Relationship", minutes: 30, icon: "phone"),
        Idea(title: "Read, paper not screen", category: "Health", minutes: 45, icon: "book"),
        Idea(title: "Tidy one drawer", category: "Home", minutes: 20, icon: "archivebox"),
        Idea(title: "Stretch", category: "Exercise", minutes: 15, icon: "figure.flexibility"),
        Idea(title: "Sort the inbox to zero", category: "Work", minutes: 45, icon: "tray"),
        Idea(title: "Plan the week", category: "Essential", minutes: 30, icon: "calendar")
    ]

    var body: some View {
        NavigationStack {
            List {
                Section {
                    NavigationLink {
                        BacklogView()
                    } label: {
                        Label("Unscheduled (\(model.backlog.count))", systemImage: "tray.full")
                    }
                    NavigationLink {
                        ProgressionView()
                    } label: {
                        Label("Quests and badges", systemImage: "rosette")
                    }
                }

                Section {
                    ForEach(ideas) { idea in
                        Button {
                            Task { await model.addIdea(title: idea.title, category: idea.category, minutes: idea.minutes) }
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: idea.icon)
                                    .frame(width: 24)
                                    .foregroundStyle(Color.accentColor)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(idea.title).foregroundStyle(.primary)
                                    Text("\(idea.category) · \(idea.minutes)m")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                } header: {
                    Text("Something to do")
                } footer: {
                    Text("Added without a time. Timely finds the slot, or fill-the-gaps does.")
                }
            }
            .navigationTitle("Explore")
        }
    }
}
