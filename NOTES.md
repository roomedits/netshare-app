# NOTES · دليل اللي هياخد الشغل بعدي

كل حاجة عن تطبيق «نت شير» (`com.mohamed.netshare`): إزاي تبنيه من الصفر، إيه اللي اتعمل فعلًا، إيه اللي لسه محتاج تجربة، وإيه اللي اكتشفته عن أندرويد 11 و realme و ColorOS.

آخر نسخة: **v1.4** (versionCode 5).

---

## 1) البناء من الصفر

### الأدوات المطلوبة

| الأداة | النسخة | من فين |
|---|---|---|
| JDK | 17 (Temurin) | `https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse` |
| Android platform | android-30 (API 30) | `https://dl.google.com/android/repository/platform-30_r03.zip` |
| Android build-tools | 30.0.3 | `https://dl.google.com/android/repository/build-tools_r30.0.3-linux.zip` |
| ZXing core | 3.5.3 | `https://repo1.maven.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar` |

مفيش Gradle ومفيش Android Studio، والبناء كله بأدوات الـSDK مباشرة.

### مكان الـSDK (اللي استخدمته)

```
/tmp/sdk/jdk/                        # JDK 17 (فك الضغط بـ --strip-components=1)
/tmp/sdk/platform/android-11/android.jar
/tmp/sdk/buildtools/android-11/      # aapt2, d8, zipalign, apksigner
/tmp/dl/zxing-core-3.5.3.jar
```

الزائد `android-11` هو اسم المجلد جوه zip بتاع API 30، مش أندرويد 11 SDK منفصل.

**مهم:** `/tmp` بيتمسح. لو البيئة اتبنت من جديد لازم تنزّل الأدوات تاني. خد بالك من مساحة القرص: الأدوات لوحدها حوالي 450 ميجا.

### الأوامر بالترتيب

```bash
export ANDROID_BT=/tmp/sdk/buildtools/android-11
export ANDROID_JAR=/tmp/sdk/platform/android-11/android.jar
export JDK=/tmp/sdk/jdk
export ZXING_JAR=/tmp/dl/zxing-core-3.5.3.jar
bash build.sh
# الناتج: build/netshare.apk
```

`build.sh` بيعمل ست خطوات:

1. `aapt2 compile --dir app/res -o build/res/resources.zip` — بيترجم الموارد.
2. `aapt2 link` — بيبني `base.apk` وبيولّد `R.java` في `build/gen`.
3. `javac` — بيترجم كل الجافا مع `android.jar` في الـbootclasspath و`zxing` في الـclasspath.
4. `d8 --min-api 26` — بيحوّل الكلاسات + zxing لـ`classes.dex`.
5. `zipfile` بايثون — بيضيف `classes.dex` جوه الـAPK (مفيش أداة `zip` على الجهاز، فبنستخدم مكتبة بايثون).
6. `zipalign` ثم `apksigner` — التوقيع بمفتاح `netshare-release.jks`.

### فخاخ واجهتها فعلاً

- **`javac` لازم `-encoding UTF-8`.** من غيره بيرمي آلاف الأخطاء `unmappable character` على النصوص العربية، لأن الـlocale الافتراضي US-ASCII. ده أول حاجة تصلحها لو النص العربي بقى `????`.
- **`sdkmanager` من `cmdline-tools` الحديث محتاج Java 17.** على Java 11 بيرمي `UnsupportedClassVersionError`. عشان كده نزّلت الـzips مباشرة بدل ما أستخدم `sdkmanager`.
- **`startTethering` و`stopTethering` مش موجودين في الـ`android.jar` العام.** لو كتبتهم مباشرة الكومبايلر هيقول `cannot find symbol`، لأنهم `@SystemApi`. لازم reflection (وده اللي في `HotspotUtils`).
- **مفتاح التوقيع لازم يفضل زي ما هو.** لو اتغير، التحديث مش هيتثبت فوق النسخة القديمة، وهيتطلب مسح البيانات.
- **الـicon في الريبو vector مش PNG.** لأن محرر جيت هاب على الويب مش بيرفع باينري بسهولة. الـPNG موجود في نسخ الـAPK المبنية.

---

## 2) اللي اتعمل فعلاً في v1.4

### الشاشة الأولى · `MainActivity.java` + `res/layout/activity_main.xml`

- زرار واحد كبير (`btnMain`) بيكبر 230dp، لونه بيتغير: داكن بإطار سيان وهو مقفول (`btn_circle_off`)، سيان مليان وهو شغال (`btn_circle`).
- `onBigTap()`: لو مفيش اسم شبكة محفوظ (`setup_done` أو `ssid` في الـSharedPreferences) بيفتح حوار الاسم والباسورد، وبعد الحفظ بيكمل على طول. غير كده بينادي `doToggle()` مباشرة.
- `doToggle()`: بيحاول `HotspotUtils.tryTether(...)`. نجح؟ خلاص. فشل؟ `HotspotUtils.openHotspotUi(...)` على طول، مفيش توست ولا حوار في النص. لو كل الـIntents فشلت، ساعتها بس رسالة عربية واحدة بتقوله يفتحها بإيده منين.
- سطر صغير تحت الزرار (`tvMini`): «شغالة · 12 ميجا · اسم الشبكة» أو «مقفولة · دوسة واحدة تشغّل».
- الائتمان «المبرمج محمد ابراهيم سليمان» بأنيميشن نيون (`ValueAnimator` بيغير الـhue كل 5.2 ثانية + `setShadowLayer`).
- زرار «الإعدادات» بيفتح `SettingsActivity`.

### الإعدادات · `SettingsActivity.java` + `res/layout/activity_settings.xml`

نفس محتوى النسخة القديمة من الشاشة الأولى، اتنقل هنا:

- حالة النقطة + زرار شغّل/اقفل.
- **كود QR** (`QrHelper` + ZXing): بصيغة `WIFI:T:WPA;S:<ssid>;P:<pass>;;`، مع escaping للرموز `\ ; , : "`. الحقول (`etSsid`, `etPass`) بتتحفظ في نفس الـprefs اللي الحوار بيقرأ منها.
- **العدّاد**: `TrafficStats.getTotalRxBytes() + getTotalTxBytes()` ناقص `session_base`. التحذير المكتوب جوه التطبيق إنه استهلاك التليفون كله مش النقطة لوحدها.
- **السقف** (`cap_bytes`) و**التايمر** (`timer_min` + `timer_start`): بيتنفذوا في `GuardService`.
- **قايمة الأجهزة**: `HotspotUtils.connectedDevices()` بيقرا `/proc/net/arp` ويصفّي على إنترفيس النقطة.
- **«متقفلش أبداً»**: `swNever` → `Prefs.neverOff` → بيشغّل/يقفل `GuardService`.
- **زرار استثناء البطارية** (`btnBattery`): `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`، ورسالة بتقول له يسمح بـ«التشغيل التلقائي» في إعدادات realme.
- **زرار إعدادات النقطة** (`btnAutoOff`): بيفتح `openHotspotUi` مع تعليمات إلغاء الإيقاف التلقائي.
- سجل الأحداث (`tvLog`) وكارت الحدود (`tvLimits`).

### الخدمة · `GuardService.java`

- Foreground service نوعها `dataSync`، بتشتغل مع أي مشاركة (مش بس لما «متقفلش أبداً» يكون مفتوح).
- `PARTIAL_WAKE_LOCK` + `WifiManager.WIFI_MODE_FULL_HIGH_PERF`، بيتقفلوا في `shutdown()` و`onDestroy()`.
- لوب كل 3 ثواني:
  - بيقرا حالة النقطة من الإنترفيس (`HotspotUtils.isHotspotOn()`).
  - لو كانت شغالة وقفلت من غير أمره، و«متقفلش أبداً» مفتوح، و`suppress_until` عدّى: بيحاول يشغّلها، ولو فشل بيبعت **إشعار قناة عالية** بصوت منبه (`USAGE_ALARM`) واهتزاز وزرار «رجّع النقطة حالًا».
  - السقف والتايمر: بيحاول يقفل، ولو فشل بيبعت إشعار.
  - جلسة جديدة: لو النقطة رجعت بعد ما كانت مقفولة أكتر من دقيقة (`off_since`)، بيصفّر العدّاد.
- `ActionReceiver`: بيستقبل زرار الإشعار، بيحاول يشغّل النقطة، ولو فشل بيفتح اللوحة.
- `BootReceiver`: بيرجّع الخدمة بعد ما التليفون يتفتح لو «متقفلش أبداً» مفتوح.

### الحدود · `HotspotUtils.java`

- `isHotspotOn()` / `hotspotIp()`: بيدور على إنترفيس اسمه `ap*`, `swlan*`, `softap*`, `wlan1`, `rndis`, `bt-pan` وعليه IPv4.
- `tryTether()`: reflection على `startTethering`/`stopTethering`. **بيتعمد ما ينفّذش التشغيل** حتى لو الميثود ظاهرة، لأن الكول باك (`OnStartTetheringCallback`) كلاس مخفي ومش ممكن نبني منه instance، وتمرير `null` كان هيوقع التطبيق بعد كده. بيرجع `R_NO_PERMISSION`.
- `openHotspotUi()`: بيجرب بالترتيب `android.settings.TETHER_SETTINGS` ← `android.settings.TETHER_PROVISIONING` ← `ACTION_WIRELESS_SETTINGS` ← `ACTION_SETTINGS`، وبيتحقق من `resolveActivity` قبل كل واحد.
- `tryDisableAutoOff()`: محاولة كتابة مفاتيح إعدادات (`hotspot_auto_off_timeout` / `hotspot_auto_off`) لو `WRITE_SETTINGS` متاح. **مش مضمونة**، والواجهة بتقولها بصراحة.

---

## 3) اللي لسه مش متأكد منه / محتاج تجربة على جهاز

1. **مفيش أي تجربة على جهاز حقيقي ولا محاكي.** البيئة اللي بنيت فيها من غير `/dev/kvm` وذاكرة 1 جيجا، فالمحاكي مستحيل. كل اللي اتأكدت منه: البناء نضيف، الـAPK موقّع، الكلاسات موجودة في الـdex، النصوص العربية سليمة جوه الموارد، والأيقونة اتفحصت بصريًا.
2. **`TETHER_SETTINGS` على ColorOS**: مش معروف إذا كان بيحترم الـIntent ده ولا بيروح على صفحة تانية. السلسلة بتغطي أربع احتمالات، بس مش متأكد إن أي واحد منهم هو «صفحة النقطة الشخصية» بالظبط على realme 7.
3. **`/proc/net/arp`**: ممكن يكون مقفول بـSELinux على أندرويد 11، وساعتها قايمة الأجهزة هتفضل فاضية. الكود بيتعامل مع ده برسالة صريحة، بس مش متأكد إيه اللي هيحصل على التليفون بتاعه.
4. **إلغاء الإيقاف التلقائي**: `tryDisableAutoOff` بيكتب مفاتيح مش موثقة. الأغلب إنها مش هتأثر على ColorOS، والاعتماد الحقيقي على إنه يقفلها بإيده من الإعدادات.
5. **استثناء البطارية + التشغيل التلقائي**: من غيرهم الخدمة هتموت على realme. التطبيق بيطلب الاستثناء وبيقول له على التشغيل التلقائي، بس مفيش تأكيد إنه عملها.
6. **`TrafficStats`**: بيقيس التليفون كله، فالسقف بيتحسب على كل حاجة مش على النقطة بس. ده في صالحه (بيمنع الزيادة) بس الرقم مش دقيق.
7. **الإشعار بصوت منبه**: قناة `alert` بتتعمل مرة واحدة أول تشغيل، وإعداداتها مش بتتغير بعد كده. لو المستخدم قفل الصوت من إعدادات النظام، مش هنعرف نرجّعه.
8. **`startForegroundService` من `BOOT_COMPLETED`**: مسموح على أندرويد 11، وممنوع من أندرويد 12 لفوق في حالات. minSdk 26 وtargetSdk 30، فلو حد رفع الـtargetSdk لازم يراجع ده.

---

## 4) أندرويد 11 / realme / ColorOS · حاجات لازم تعرفها

- **إنشاء نقطة الاتصال مش متاح لتطبيق عادي.** الصلاحية `TETHER_PRIVILEGED` لتطبيقات النظام بس. أي تطبيق في المتجر بيقول غير كده إما بيفتح إعدادات النظام أو بيعمل Wi-Fi Direct + بروكسي. متحاولش تلتف حوالين ده، ومتوعدش المستخدم بيه.
- **فلتر الـnon-SDK على أندرويد 9+** بيقفل معظم الـhidden APIs، فحتى الـreflection على `startTethering` غالبًا هيرجع `NoSuchMethodException`. ده متوقع ومتعامل معاه.
- **`Settings.Panel.ACTION_INTERNET_CONNECTIVITY`** (أندرويد 10+) بيفتح شيت صغير فيه سويتش النقطة، ومش نفس صفحة النقطة الشخصية. أنا شلته من السلسلة لأن الطلب كان صفحة النقطة نفسها.
- **realme/ColorOS بيقفل الـforeground services** لو التطبيق مش مستثنى من تحسين البطارية ومش مسموح له بالتشغيل التلقائي. من غير الاتنين دول، «متقفلش أبداً» مش هتشتغل على أندرويد 11 عندهم مهما عملت.
- **`POST_NOTIFICATIONS`** مطلوب من أندرويد 13؛ على 11 الإشعارات مسموحة تلقائي. الكود بيطلبه بس لو الـSDK 33+.
- **`WifiManager.WifiLock`** deprecated من API 29 بس لسه شغال، وبيأثر على راديو الواي فاي كعميل مش على الـAP نفسه. الـwakelock هو اللي بيمنع النوم فعلاً.
- **جدول ARP** ممكن يبان فاضي لحد ما يحصل ترافيك من الجهاز المتصل.

---

## 5) حاجات تشغيلية عن الريبو والحسابات

- الريبو تحت حساب **roomedits** (حساب بلوج الديكور). حساب التطبيقات التاني **momo9596** فيه Fast-PhoneNet و NetBooster و RouterDoctor و netfix. النقل من Settings ← Transfer repository من غير خسارة تاريخ.
- **أدوات جيت هاب المتاحة بتقرا وبتعمل issues/PRs بس.** مفيش أداة إنشاء ريبو ولا رفع ملفات، فالرفع اتعمل من المتصفح على github.com بمحرر الملفات. أي حد بعده هيعمل نفس الحاجة.
- **الملفات الباينري** (زي الأيقونة PNG) مش بتترفع من محرر النص؛ بترفع من صفحة Upload ثم بتتسمى بـRename.
- **درايف**: التطبيق بيترفع على **likesport12345@gmail.com**، ومتشارك «أي حد معاه اللينك» (reader). آخر نسخة v1.4: `1U5_r_8fkNDecwjNQADRefU1j2rCpsym3`.
- **التحقق من اللينك**: `curl -sL "https://drive.usercontent.google.com/download?id=<ID>&export=download&confirm=t"` من غير كوكيز، وبعدها قارن الـMD5 بالملف المبني. لو رجّع HTML يبقى اللينك مش عام.
