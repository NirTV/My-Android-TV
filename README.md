# NirTV

A light home screen for Android TV boxes and TVs. No ads, no accounts, no tracking.

> **Beta.** It is tested in simulation on Android 8 to 14. Beta 2 worked on one real device with Android TV 14; the phone remote worked on a real device in beta 4. The interface is in Hebrew for now.

- Shows your own apps, and fits itself to what is installed on the device.
- Can turn off the original home screen and parts you don't need, and can turn them back on.
- Can show weather, series and films. Each is off until you turn it on.
- A light mode for devices with little memory.
- A remote on your phone, without installing an app. Off until you turn it on.

## Install

You need a device with **Android TV or Google TV, Android 8.0 or later**. It does not run on Samsung, LG, VIDAA, Roku, Apple TV or Fire TV with Vega OS.

1. On the TV, open Google Play and install **Downloader** by AFTVnews.
2. Open Downloader, enter this address and press Go: `github.com/NirTV/My-Android-TV/raw/main/NirTV.apk`
3. Android asks for permission to install from Downloader. Allow it, go back and press Install.
4. Open the app and follow the setup on the screen.

Without Downloader: copy [NirTV.apk](https://github.com/NirTV/My-Android-TV/raw/main/NirTV.apk) to a USB stick and open it with a file manager on the TV.

## What setup asks for

The basic home screen needs no special permission. For the Home button, turning off the original home screen and lightening, setup asks you to turn on USB debugging and approve the app once. The app uses it only on the device itself. Some makers block this; then you still get the home screen.

On many devices the Home button keeps opening the original home screen until that one is turned off. The last step of setup offers this. If you leave it on, open NirTV from the list of apps.

NirTV does not ask for accessibility access, and does not read messages or notifications.

USB debugging also lets other devices on your network ask to connect. Android shows a question each time: refuse what you don't recognise. You can turn USB debugging off, and then these extra features stop.

## Phone remote

1. On the TV, press the phone icon on the home screen and turn the remote on.
2. With the phone on the same Wi-Fi, scan the code with its camera and open the link.
3. That is all, there is no code to type. The shortcuts on the remote are the apps on the TV's home screen, in the same order. On an iPhone, the page explains how to keep it as an icon.

The remote needs the access to the device that the setup asks for, approved once on the TV. On a device that does not allow it, the remote cannot work.

Whoever scans the code can control the TV. Turning the remote off disconnects all phones. While it is on, the device stays reachable in sleep and uses slightly more power. The phone talks to the TV only inside your home network, but without encryption, so don't type passwords with it on a network you share with people you don't trust.

## Privacy

There is no server of ours, and nothing about your use is collected. The app goes online only to check GitHub for a new version and, for widgets you turned on, to these services: Open-Meteo, TVmaze and Wikidata. Like any website, they see your IP address and what is asked, such as the city you picked.

## Undo

Settings has a switch for the original home screen and for every part that was turned off. Turned on with that switch, the original home screen stays on until the next power off.

**To remove the app**, open its settings (the gear), choose "החזרה למצב המקורי" (Back to the original state) and then "החזר הכול" (Restore everything). When it is done, choose "הסרת האפליקציה" (Remove the app) in the same window. If you uninstall any other way, the device may be left without a home screen. Then turn USB debugging off.

## Risk

Turning off system parts can cause faults on some models. The app asks after a restart whether all works, and undoes its changes if nobody answers. It comes without warranty.

## Build

`./build.sh` makes `dist/NirTV.apk`; the tools it needs are listed at its top. Without the release key it signs with a new key of yours, and Android treats that as a different app.

## Licence and credits

NirTV is free software under the GNU General Public License, version 3 or later; see [LICENSE](LICENSE). You may use, change and share it. If you share a changed version, share its source code under the same licence. Third-party notices are in [NOTICES.md](NOTICES.md).

---

<div dir="rtl">

# NirTV

מסך בית קל לסטרימרים ולטלוויזיות Android. בלי פרסומות, בלי חשבון ובלי מעקב.

**גרסת בטא**, שנבדקת בהדמיה. בטא 2 עבדה על מכשיר אמיתי אחד עם Android TV 14. השלט בנייד עבד על מכשיר אמיתי בבטא 4.

## התקנה

צריך מכשיר עם **Android TV או Google TV, מגרסה 8.0 ומעלה**. האפליקציה לא פועלת על Samsung, LG, VIDAA, Roku, Apple TV ו-Fire TV עם Vega OS.

1. בטלוויזיה פותחים את Google Play ומתקינים את **Downloader** של AFTVnews.
2. פותחים את Downloader, מקלידים את הכתובת ולוחצים Go: <span dir="ltr">`github.com/NirTV/My-Android-TV/raw/main/NirTV.apk`</span>
3. Android מבקש אישור להתקין דרך Downloader. מאשרים, חוזרים אחורה ולוחצים "התקנה".
4. פותחים את האפליקציה וממשיכים לפי ההוראות על המסך.

## שלט בנייד

1. בטלוויזיה לוחצים על סמל הטלפון במסך הבית ומדליקים את השלט.
2. כשהטלפון מחובר לאותה רשת Wi-Fi, סורקים את הקוד עם המצלמה ופותחים את הקישור.
3. זה הכול, אין קוד להקליד. קיצורי הדרך בשלט הם האפליקציות שבמסך הבית של הטלוויזיה, באותו סדר. באייפון הדף מסביר איך לשמור אותו כסמל.

השלט צריך את הגישה למכשיר שההגדרה הראשונה מבקשת, ומאשרים אותה פעם אחת בטלוויזיה. במכשיר שלא מאפשר אותה השלט לא יכול לעבוד.

מי שסורק את הקוד יכול לשלוט בטלוויזיה. כיבוי השלט מנתק את כל הטלפונים. כשהוא דלוק, המכשיר נשאר זמין גם במצב שינה וצורך מעט יותר חשמל. הטלפון מדבר עם הטלוויזיה רק בתוך הרשת הביתית, אבל בלי הצפנה, ולכן לא מקלידים דרכו סיסמאות ברשת שמשותפת עם אנשים שלא סומכים עליהם.

## פרטיות

אין לנו שרת, ושום מידע על השימוש לא נאסף. האפליקציה יוצאת לאינטרנט רק כדי לבדוק ב-GitHub אם יש גרסה חדשה, ובשביל ווידג'טים שהפעלתם. השירותים האלה רואים את כתובת ה-IP ואת מה שביקשתם, למשל העיר שבחרתם.

## כפתור הבית

בהרבה מכשירים כפתור הבית ממשיך לפתוח את מסך הבית המקורי עד שמכבים אותו. השלב האחרון בהגדרה מציע את זה. אם משאירים אותו דלוק, פותחים את NirTV מרשימת האפליקציות.

## ביטול

בהגדרות יש מתג להחזרת מסך הבית המקורי ומתג לכל רכיב שכובה. **כדי להסיר את האפליקציה** בוחרים בהגדרות שלה "החזרה למצב המקורי" ואז "החזר הכול". כשזה מסתיים בוחרים באותו חלון "הסרת האפליקציה". בהסרה בדרך אחרת המכשיר עלול להישאר בלי מסך בית.

## רישיון

תוכנה חופשית ברישיון GPL, גרסה 3 ומעלה. מותר להשתמש, לשנות ולהפיץ. מי שמפיץ גרסה ששינה צריך לפרסם גם את הקוד שלה באותו רישיון.

</div>
