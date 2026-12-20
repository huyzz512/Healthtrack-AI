# Slate / teal visual audit and motion specification

Audit: green canvas/card/text compete; headers and 24dp padding hide useful content;
onboarding/timeline lack progression; water lacks a target cue; oversized add button
dominates navigation; chat lacks sender cues and a keyboard-safe composer; line
charts appear abruptly and the shimmer repeats indefinitely.

Tokens: light canvas #F8FAFC, surface #FFFFFF, border #E2E8F0, text #0F172A,
secondary #64748B. Brand accent #0D9488 is reserved for graphics; accessible ink /
white-label button fill #0F766E preserves the existing >=4.5:1 contrast assertions.
The connected UI retains #475569 secondary ink on its stronger mint / grey containers;
#64748B would fall below 4.5:1 there. Product surfaces use #64748B at >=4.5:1.
Dark canvas #0B1120, surface #1E293B, border #334155, text #F8FAFC,
secondary #94A3B8, primary #2DD4BF. Existing darker semantic metric inks remain AA.

Layout: 8/16/20/24/32dp spacing, 20dp card radius/padding, hairline borders,
1dp soft elevation, 48dp minimum touch targets. Inter / tnum remains; number weight
is bold and labels wrap. Large text uses one metric column and compact navigation.

Motion: 240–280ms eased fade/slide, 0.97 press scale and damped spring release.
Animation changes are presentation-only. Read animator duration scale, observe
changes, suppress decorative motion at zero, and rely on Compose duration scaling.
Loading sheen and typing dots use finite animations; no infinite test-clock loops.

Chat: sender avatar and contrasting bubbles, finite entrance, pinned composer with
IME insets. Existing draft, consent, send, record validation and ViewModel events
are unchanged. No API, repository, fixture, state model or business rule edits.
