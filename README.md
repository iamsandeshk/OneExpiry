# OneExpire

Tracks when things expire: food, medicine, warranties, insurance and documents.
Kotlin and Views, with SESL 9 components for the One UI 9 look. Android 8.0 or later.

Text uses the system font family `sec`, Samsung's own font on Galaxy phones. Other phones show their
default font, because Samsung's fonts can't be redistributed.

## Build

Open the folder in Android Studio, or run `./gradlew :app:assembleDebug`.
Needs JDK 21 and the Android SDK platform 37. The One UI libraries are in `libs-repo/`.

- `./gradlew :app:testDebugUnitTest` runs the tests and saves a picture of every screen to `app/build/screens`.
- `./gradlew :app:assembleRelease` builds for ARM phones, signed with your debug key. Set your own key before you publish.

## Where things are

| Folder | What it does |
| --- | --- |
| `data/` | Room database, settings, photos, backup file |
| `core/` | Reading dates from label text, planning reminders, choosing how loud an alert is |
| `reminders/` | Alarm scheduling, notifications, ringing |
| `ui/` | Screens |

## How reminders work

The app keeps one exact alarm pending, for the next reminder that is due. When it fires, everything
that came due since the last time is delivered, so reminders missed while the phone was off
arrive after a restart.

How loud an alert is comes from two answers: how often the person opens the app, and how often they
use the item. The louder one wins, and it can be changed for each item.

| Style | What happens |
| --- | --- |
| Standard | Quiet notification |
| Priority | Pops up with sound |
| Ring | Rings like an alarm for up to a minute, over the lock screen |

Everything stays on the phone. The app has no internet permission, and text recognition runs offline.
