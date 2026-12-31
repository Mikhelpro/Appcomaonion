# Second Brain 1.0

## Build
Every push runs Actions > Build APK. Download `SecondBrain-apk`, unzip, install. New builds update in place.

The signing key (`app/personal.keystore`) is in this repository. While the repository is public, anyone can sign
an APK that installs over this app, so only install APKs from your own builds. Before storing sensitive data,
replace the key and keep it in a GitHub secret.

## Set up on the phone
- Gemini: paste an API key from Google AI Studio in Settings. Free-tier data may be used by Google to improve products.
- Telegram: create a bot with @BotFather, paste the token, then send the shown `/pair` code to your bot.
- Set the app's battery use to Unrestricted so Telegram and reminders are not delayed.
- Amharic: tap EN to switch voice input. Voice and spoken replies depend on what the phone's speech engine supports.

## Parts
| File | Job |
|---|---|
| assets/core.js | Sorting, dates (incl. Ethiopian clock), search, insights, briefing, Telegram commands |
| assets/index.html | Screens |
| MainActivity | Voice, speech, calendar, backup, Gemini bridge |
| Vault / Backup | Encryption on the phone / passphrase backup |
| Reminders | Alarms and daily briefing |
| TelegramService, Telegram | Bot |

## Limits
- Offline sorting is rule-based; Amharic rules are basic (Gemini re-checks Amharic messages typed in the app when on).
- Dates use the Gregorian calendar; Ethiopian calendar dates are not read.
- Search matches words, not meaning. No on-device model.
- Calendar: shows the next 7 days; "Calendar" on a task opens a prefilled event. No automatic two-way sync.
- Telegram captures and controls; it does not chat with Gemini. Delivery can lag while the phone sleeps.
- Briefings are prepared 30 days ahead, refreshed whenever the app saves.

## Test on the phone before relying on it
Reminder with the app closed; reminder after reboot; Amharic voice input; Gemini reply; Telegram /tasks with the app closed;
export then restore a backup; install a second build over the first.
