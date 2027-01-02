import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit
import os

@main
struct NeonCardBundle: WidgetBundle {
    var body: some Widget { CardWidget() }
}

/// The card: the film's picture or the video's thumbnail is all of it, dark only where the words
/// and the keys lie. While the TV rests it is one slim line with the remote.
struct CardWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: CardAttributes.self) { context in
            let _ = Logger(subsystem: "com.neontokyo.remote", category: "drawn").notice("\(context.state.title, privacy: .public) \(context.state.on ? "on" : "off", privacy: .public)")
            LockCard(tv: context.attributes.tv, s: context.state)
                .activityBackgroundTint(Color(red: 0.02, green: 0.043, blue: 0.118))
                .activitySystemActionForegroundColor(.white)
                .widgetURL(Go.remote)
        } dynamicIsland: { context in
            let s = context.state
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Cover(s: s, small: true).frame(width: 78, height: 44).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous)).padding(.leading, 4)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    Link(destination: Go.type) { Image(systemName: "keyboard").font(.system(size: 20)).frame(width: 44, height: 44) }.tint(.white)
                }
                DynamicIslandExpandedRegion(.center) {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(s.playing ? s.title : context.attributes.tv).font(.system(size: 15, weight: .semibold)).lineLimit(1)
                        Text(s.playing ? s.artist : "Nothing playing").font(.system(size: 13)).foregroundStyle(.white.opacity(0.65)).lineLimit(1)
                    }.frame(maxWidth: .infinity, alignment: .leading)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    if s.playing { VStack(spacing: 6) { Line(s: s); Keys(s: s, height: 38) }.padding(.top, 4) }
                }
            } compactLeading: {
                Cover(s: s, small: true).frame(width: 34, height: 21).clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            } compactTrailing: {
                Image(systemName: s.playing ? (s.on ? "play.fill" : "pause.fill") : "tv").font(.system(size: 13)).foregroundStyle(Go.blue)
            } minimal: {
                Image(systemName: "tv").font(.system(size: 13)).foregroundStyle(Go.blue)
            }
            .widgetURL(Go.remote)
            .keylineTint(Go.blue)
        }
    }
}

enum Go {
    static let remote = URL(string: "neonremote://open?what=remote")!
    static let type = URL(string: "neonremote://open?what=type")!
    static let blue = Color(red: 0.22, green: 0.77, blue: 1)
}

private struct LockCard: View {
    let tv: String
    let s: CardAttributes.ContentState

    var body: some View {
        if s.playing { full } else { slim }
    }

    private var full: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 6) {
                Image(systemName: "tv").font(.system(size: 11, weight: .semibold))
                Text(tv).font(.system(size: 12.5, weight: .medium)).lineLimit(1)
                Spacer(minLength: 8)
                Link(destination: Go.type) { Image(systemName: "keyboard").font(.system(size: 15, weight: .medium)).frame(width: 40, height: 24) }
                    .accessibilityLabel("Type on the TV")
            }
            .foregroundStyle(.white.opacity(0.88))
            Spacer(minLength: 2)
            Text(s.title).font(.system(size: 17, weight: .semibold)).lineLimit(1)
            if !s.artist.isEmpty { Text(s.artist).font(.system(size: 13.5)).foregroundStyle(.white.opacity(0.82)).lineLimit(1) }
            Line(s: s).padding(.top, 6)
            Keys(s: s, height: 42).padding(.top, 4)
        }
        .foregroundStyle(.white)
        .shadow(color: .black.opacity(0.55), radius: 5, y: 1)
        .padding(EdgeInsets(top: 11, leading: 17, bottom: 8, trailing: 17))
        .frame(maxWidth: .infinity, minHeight: 156, maxHeight: 160)
        .background {
            ZStack {
                Cover(s: s)
                LinearGradient(stops: [.init(color: .black.opacity(0.42), location: 0), .init(color: .black.opacity(0.16), location: 0.3), .init(color: .black.opacity(0.84), location: 1)], startPoint: .top, endPoint: .bottom)
                // (night right behind the title: a pale sun in the picture took the end of it, critic round 70)
                LinearGradient(stops: [.init(color: .black.opacity(0.46), location: 0), .init(color: .black.opacity(0.3), location: 0.42), .init(color: .clear, location: 0.78)], startPoint: .leading, endPoint: .trailing)
            }
        }
        .clipped()
    }

    private var slim: some View {
        HStack(spacing: 12) {
            Image(systemName: "tv").font(.system(size: 17, weight: .medium)).foregroundStyle(Go.blue)
            VStack(alignment: .leading, spacing: 1) {
                Text(tv).font(.system(size: 15, weight: .semibold)).lineLimit(1)
                Text("Nothing playing").font(.system(size: 13)).foregroundStyle(.white.opacity(0.65))
            }
            Spacer()
            Link(destination: Go.type) { Image(systemName: "keyboard").frame(width: 44, height: 40) }.accessibilityLabel("Type on the TV")
            Link(destination: Go.remote) { Image(systemName: "appletvremote.gen4.fill").frame(width: 44, height: 40) }.accessibilityLabel("Remote")
        }
        .font(.system(size: 18)).foregroundStyle(.white)
        .padding(EdgeInsets(top: 12, leading: 18, bottom: 12, trailing: 8))
    }
}

/// The picture, or the night with a light in it until it has come.
private struct Cover: View {
    let s: CardAttributes.ContentState
    var small = false

    var body: some View {
        // (over a clear ground that takes the size it is given: the picture never decides it)
        Color.clear.overlay {
            if let big = CardArt.image(s.art, small: small) { Image(uiImage: big).resizable().scaledToFill() }
            else if let t = s.tiny, let small = UIImage(data: t) { Image(uiImage: small).resizable().interpolation(.high).scaledToFill().blur(radius: 3).scaleEffect(1.08) }
            else { LinearGradient(colors: [Color(red: 0.08, green: 0.32, blue: 0.56), Color(red: 0.03, green: 0.07, blue: 0.2)], startPoint: .topLeading, endPoint: .bottomTrailing) }
        }.clipped()
    }
}

/// Where it is. It runs on by itself on the lock screen, with nothing sent.
private struct Line: View {
    let s: CardAttributes.ContentState

    var body: some View {
        if s.duration > 0 {
            HStack(spacing: 9) {
                Group {
                    if s.on { Text(timerInterval: s.start...s.end, countsDown: false) } else { Text(clock(s.position)) }
                }.frame(width: 48, alignment: .leading)
                Group {
                    if s.on { ProgressView(timerInterval: s.start...s.end, countsDown: false, label: { EmptyView() }, currentValueLabel: { EmptyView() }) } else { ProgressView(value: s.share) }
                }.progressViewStyle(.linear).tint(.white)
                Group {
                    if s.on { Text(timerInterval: s.start...s.end, countsDown: true) } else { Text(clock(s.duration - s.position)) }
                }.multilineTextAlignment(.trailing).frame(width: 48, alignment: .trailing)
            }
            .font(.system(size: 11, weight: .medium)).monospacedDigit().foregroundStyle(.white.opacity(0.85)).lineLimit(1).minimumScaleFactor(0.8)
        } else {
            Text("LIVE").font(.system(size: 11, weight: .bold)).foregroundStyle(Go.blue)
        }
    }

    private func clock(_ t: Double) -> String {
        let n = Int(max(0, t)), h = n / 3600, m = n / 60 % 60, sec = n % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, sec) : String(format: "%d:%02d", m, sec)
    }
}

/// Quieter, ten back, pause, ten on, louder, the remote.
private struct Keys: View {
    let s: CardAttributes.ContentState
    let height: CGFloat

    var body: some View {
        HStack(spacing: 0) {
            key("speaker.minus.fill", "voldown", "Quieter", 17)
            key("gobackward.10", "back10", "Back 10 seconds", 21)
            key(s.on ? "pause.fill" : "play.fill", s.on ? "pause" : "play", s.on ? "Pause" : "Play", 26)
            key("goforward.10", "fwd10", "On 10 seconds", 21)
            key("speaker.plus.fill", "volup", "Louder", 17)
            Link(destination: Go.remote) { Image(systemName: "appletvremote.gen4.fill").font(.system(size: 20)).frame(maxWidth: .infinity, minHeight: height).contentShape(Rectangle()) }
                .accessibilityLabel("Remote")
        }.foregroundStyle(.white)
    }

    private func key(_ icon: String, _ press: String, _ label: String, _ size: CGFloat) -> some View {
        Button(intent: PressIntent(press)) {
            Image(systemName: icon).font(.system(size: size, weight: .medium)).contentTransition(.symbolEffect(.replace)).frame(maxWidth: .infinity, minHeight: height).contentShape(Rectangle())
        }.buttonStyle(.plain).accessibilityLabel(label)
    }
}
