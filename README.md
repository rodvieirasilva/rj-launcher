# Mi Box Launcher

Launcher خفيف لـ Xiaomi Mi Box 4 (Android TV 9). التصميم: شاشة رئيسية فيها أربع بطاقات ثابتة بالترتيب
**YouTube ← ثمانية ← YouTube Music ← Other**، و"Other" يفتح قائمة بباقي التطبيقات المثبّتة.
الحركات (تكبير البطاقة المحددة وجيرانها، مؤشر ينزلق تحتها، قائمة تطلع من تحت) كلها transform وalpha فقط عشان الجهاز ضعيف.

- Java فقط، بدون أي مكتبات خارجية. `minSdk 21`، `targetSdk 34`.
- يقرأ التطبيقات من النظام، ويتحدّث تلقائياً لما تثبّت أو تحذف تطبيق.
- حالة الاختبار: لم يُجرَّب على جهاز حقيقي بعد.

## تغيير البطاقات الثلاث

عدّل `app/src/main/java/app/mibox/launcher/Pins.java`. المطابقة بالترتيب: اسم الحزمة، ثم اسم التطبيق الكامل، ثم جزء من الاسم.
لمعرفة أسماء الحزم من الجهاز:

```
adb shell pm list packages | grep -i -E "youtube|thmanyah"
```

أسماء حزم ثمانية في الملف مأخوذة من صفحات Play Store العامة، فتأكد منها على جهازك.

## البناء

الطريقة المعتمدة: GitHub Actions (`.github/workflows/build.yml`). كل push على `main` يبني الـ APK ويرفعه كـ artifact.
أي tag يبدأ بـ `v` (مثل `v1.0.0`) يرفق الـ APK بصفحة Release.

محلياً: يلزم JDK 17 وAndroid SDK (platform 34) وGradle 8.7 أو أحدث:

```
gradle assembleDebug
# الناتج: app/build/outputs/apk/debug/app-debug.apk
```

الـ APK موقّع بمفتاح debug ثابت موجود في `app/debug.keystore` (مقصود، لتتمكن من التحديث فوق النسخة القديمة بـ `adb install -r`).

## التثبيت على Mi Box 4

1. في الجهاز: Settings ← Device Preferences ← About، اضغط Build سبع مرات. ثم من Developer options فعّل USB debugging.
2. من الكمبيوتر على نفس الشبكة: `adb connect <IP-الجهاز>:5555` ووافق على الطلب في الشاشة.
3. سجّل الـ launcher الحالي قبل أي تغيير (ستحتاجه للتراجع):
   ```
   adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
   ```
4. ثبّت: `adb install -r mibox-launcher.apk`
5. عيّنه كشاشة رئيسية:
   ```
   adb shell cmd package set-home-activity app.mibox.launcher/.MainActivity
   ```
6. اضغط زر Home. إذا رجعك للـ launcher القديم، عطّل القديم **بعد** ما تتأكد أن الجديد يشتغل:
   ```
   adb shell pm disable-user --user 0 <اسم-الحزمة-من-الخطوة-3>
   ```

## التراجع

```
adb shell pm enable <اسم-الحزمة-القديمة>
adb shell cmd package set-home-activity <المكوّن-القديم-من-الخطوة-3>
adb uninstall app.mibox.launcher
```

## ما هو غير موجود حالياً

- نقل البطاقات أو إخفاء التطبيقات من الجهاز نفسه: الترتيب ثابت من `Pins.java`.
- خط IBM Plex Sans Arabic الموجود في التصميم: التطبيق يستعمل خط النظام.
