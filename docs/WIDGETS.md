# Widgets and integrations

The back of the phone can show two kinds of thing that are not part of the panel's own
furniture:

- **Widgets**: something drawn on a page, such as a clock face, a battery or the next meeting.
  They live in `dev.kb896.aiusage.widget`, are placed by the user, and are drawn by
  `rear/WidgetLayer`.
- **Integrations**: another app's ongoing notification (a navigation, a delivery, a ride),
  read into a typed state and shown as a live-activity card. They are read in the main
  process by `NotificationRelay` and drawn on the back by `rear/LiveCardPainter`.

Either one is **one file plus one line in a registry**. Saving, the settings screen,
lifecycle and layout all belong to the framework, so every widget behaves like its neighbours.

## Writing a widget

```kotlin
package dev.kb896.aiusage.widget

class BatteryRing : RearWidget() {
    override val id = "battery.ring"                  // saved in configs: never change it
    override val displayName = "Battery"
    override val sizes = listOf(WidgetSize(0.4f, 0.6f)) // fractions of the area right of the cameras
    override val keepsAspect = true
    override val needs = setOf(WidgetData.BATTERY)    // the host starts the source only while it is on screen
    override val options = listOf(
        WidgetOption.Colour("ring", "Ring colour", default = 0xFF3DDC84.toInt()),
        WidgetOption.Toggle("percent", "Show percentage", default = true),
    )

    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: android.graphics.Canvas, frame: WidgetFrame) {
        val level = frame.inputs.battery?.percent ?: return
        val b = frame.bounds
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = 14f
        paint.color = frame.settings.colour("ring")
        canvas.drawArc(b.left + 10f, b.top + 10f, b.right - 10f, b.bottom - 10f, -90f, 3.6f * level, false, paint)
    }
}
```

Then add one line to `WidgetRegistry.factories`:

```kotlin
{ BatteryRing() },
```

That is all. The widget now appears in the settings, where its options are rendered by
`ui/WidgetOptionRows` with the same Miuix rows as everything else. Its settings are saved
per instance in `PanelConfig.widgets`, and it is attached and detached as its page comes and goes.

The rules:

- **Constructing a widget must do nothing.** The registry builds one of each on the phone
  side to read its name and options. Start receivers, queries and bitmaps in `onAttach`,
  and stop them in `onDetach`.
- **Draw in panel units, inside `frame.bounds`.** The canvas is clipped to them. The bounds
  never reach under the cameras: layouts are fractions of `PanelArea`, which starts right of
  the cutout.
- **Use `frame.style`** for the face, the accent and the corner radius, and `NativeKit` for
  the time pill, fading text, glows and spinners, so your widget matches the others.
- **Return true from `animating()`** only while something is moving. The panel redraws on
  demand, and an idle panel should cost nothing.
- **Option keys and choice ids are saved.** Never rename them. A value that cannot be read
  falls back to the default (`WidgetSettings`), and keys this build does not know are kept.

The option types are `Toggle`, `Choice`, `Colour`, `Slider`, `Image` (picked and stored
by the app) and `Permission` (a runtime permission the widget needs, shown as a row that
asks for it). `dependsOn` shows an option only while a switch is on.

## Writing an integration

An integration is two pure steps: **parse** the notification into a state of your own,
then turn that state into a **card**. Neither step touches Android types: the relay hands
you a `NotificationSnapshot`, so a parser is tested against fixtures written in a unit test.

```kotlin
class FoodDelivery : NotificationIntegration<FoodDelivery.State>() {
    data class State(val minutes: Int?, val status: String)

    override val id = "example.food"
    override val displayName = "Food delivery"
    override val match = NotificationMatch(packages = setOf("com.example.food"))
    override val options = listOf(WidgetOption.Toggle("bar", "Show progress", default = true))

    override fun parse(n: NotificationSnapshot, settings: WidgetSettings): State? {
        if (n.title.isBlank()) return null
        val minutes = Regex("""(\d+)\s*min""").find(n.lines.joinToString(" "))?.groupValues?.get(1)?.toInt()
        return State(minutes, n.title)
    }

    override fun card(state: State, n: NotificationSnapshot, settings: WidgetSettings) = LiveCard(
        source = id,
        big = state.minutes?.toString() ?: "Soon",
        unit = if (state.minutes != null) "min" else "",
        headline = state.status,
        busy = state.minutes == null,
        progress = if (settings.bool("bar") && n.progressMax > 0) n.progress.toFloat() / n.progressMax else -1f,
    )
}
```

Then add one line to `IntegrationRegistry.all`. This example is the test fixture in
`NotificationIntegrationTest`, so it is known to compile and to work.

What the snapshot gives you: the standard extras (`title`, `text`, `bigText`, `subText`,
`infoText`), the progress, the `when`/chronometer, the action titles, every other extra
that is text or a number (`extras`), and, for apps that draw their own layout with
RemoteViews, the words in that layout in order (`remoteTexts`). `lines` is all of them in
the order to trust them.

The card is laid out like the reference live activity: a big figure and its unit, a thin
bar, a headline, a quieter line (with a spinner when `busy`), a picture on the right (the
notification's large icon unless you name another, tinted white when `heroMono`) and the
notification's buttons along the bottom. Tapping it opens the app on the front screen.

### Priority

`LivePriority` says when the card may come to the front by itself:

| priority     | over the clock page | over the music page          |
|--------------|---------------------|------------------------------|
| `QUIET`      | no                  | no                           |
| `OVER_CLOCK` | yes                 | only if the user turns on "Show over music" |
| `OVER_MEDIA` | yes                 | yes                          |

It never comes over a ringing call, a shared picture, the control centre or a finger on the
panel, and never wakes the panel. Once the user puts the live panel away, it stays away
until the notification ends and a new one starts (`LiveArbiter`, `RearDialView.integrationToFront`).

### Ideas, and where they would differ

- **Uber, Bolt**: Uber already has a hand-written reader (`service/UberLive`). Porting it
  would make it a parse/card pair like the above.
- **Wolt, Foodora**: match their package, read "Arriving in N min" in each language you
  care about, and make `busy` true while the restaurant is preparing.
- **A timer**: match the clock app's package with `category = "progress"` or
  `chronometer = true`, and count down from `whenMs` in `card()`. The plain live card
  already shows chronometers, so this is only worth it for a different layout.

## Built-ins: the clock, the weather line and the music page

These were never widgets: RearDialView draws them from fields of `PanelConfig`, and each
is tangled with the rest of the panel (the clock morphs into always-on and onto the live
panel, and the music page's controls travel between pages). They are registered as
**adapters** (`LegacyWidgets`, `hostDrawn = true`). The registry and the config know them,
and layout can place them, but the panel keeps drawing them with its own code from the
settings they always had.

## Config and migration

`PanelConfig.widgets` is a `WidgetsConfig`: the placed instances (type, uid, page, settings,
normalised frame) and each integration's prefs. It is **null in every config saved before
widgets existed**. Read it through `PanelConfig.widgetsResolved`, which puts the built-ins
in and repairs anything odd (`WidgetMigration.resolve`), and edit it with
`PanelConfig.withWidgets { ... }`. The first edit writes the migrated block. A type this
build does not know is kept and not drawn, so a config from a newer build survives a round
trip through an older one.

## Out of scope: plugins in other APKs

Widgets and integrations are compiled into the app. The design leaves room for separate
APKs: an integration is already a pure function from a snapshot to a serialisable
`LiveCard`, and a widget is described by data (`id`, `options`, `sizes`). A plugin could
be bound over AIDL or a content provider that receives the snapshot and returns the card,
or receives a frame and returns a drawing, such as a `Picture` or a bitmap. Nothing here
does that yet.
