# 🤖 AGENT.md — نقشهٔ پروژه Nava TV

> این فایل راهنمای کاری من (ایجنت) و هر کسی‌ست که می‌خواد روی این ریپو کار کنه.
> هدفش اینه که بدون خوندن کل کد، سریع بدونی هر چیز کجاست و برای هر تغییر باید کدوم خط/تابع رو دست بزنی.
>
> **مبنا:** نسخهٔ **1.3.1** — تغییرات نسبت به 1.2.1:
> 1) **تنظیمات:** Sound کامل داخلی شد (نوار ولوم خود لانچر)، Wi-Fi اول پنل شناور سیستم را باز می‌کند و اگر TV پشتیبانی نکرد به Settings برمی‌گردد، Language/Cursor عمداً به Settings می‌روند (زبان کل سیستم و سرویس دسترسی‌پذیری هستند و اپ عادی نمی‌تواند عوض کند).
> 2) **تب Apps:** صفحهٔ مدیریت اپ‌ها (Open / Clear cache / Clear all data / Uninstall) با تلاش مستقیم و fallback به صفحهٔ App info سیستم.
> 3) **کیبورد فارسی** به چرخهٔ کیبوردهای سرچ اضافه شد (EN → RU → SYM → FA)؛ تایپ مستقیم حروف فارسی.
> 4) نسخه 1.3.0 و `build.sh` حالا با `-encoding UTF-8` کامپایل می‌کند.

---

## 📌 پروژه در یک نگاه

| مورد | مقدار |
|---|---|
| نوع پروژه | لانچر (Launcher / Home) برای Android TV |
| زبان | Java 8 (بدون Kotlin) |
| بستهٔ اپ (package) | `tv.nava.home` |
| نسخه | `versionName = 1.2.1` ، `versionCode = 2` |
| minSdk / targetSdk | 26 (اندروید 8) / 34 |
| سیستم بیلد | ❌ نه Gradle — فقط `build.sh` با `javac + d8 + aapt2 + apksigner` |
| تعداد فایل سورس | **فقط ۱ فایل:** `src/tv/nava/home/MainActivity.java` (~1347 خط) |
| مجوز | MIT |
| اینترنت | اپ هیچ مجوز اینترنتی ندارد (`ACCESS_NETWORK_STATE` فقط برای نمایش وضعیت شبکه) |

**معماری کلی:** هیچ Layout یا `res/` وجود ندارد. کل UI (هوم، جستجو، تنظیمات، استور، ساعت) با `Canvas` و `Paint` دستی روی یک `View` به اسم `Home` رسم می‌شود. ورودی فقط از طریق دکمه‌های ریموت (D-pad) با متد `handle()` پردازش می‌شود.

---

## 🗂 نقشهٔ فایل‌ها — هر فایل دقیقاً چیکار می‌کنه؟

| فایل | نقش | ارزش دست‌زدن |
|---|---|:---:|
| `src/tv/nava/home/MainActivity.java` | **قلب پروژه** — Activity اصلی + کلاس داخلی `App` (مدل اپ نصب‌شده) + کلاس `Home extends View` (تمام رندر و ورودی) | ⭐⭐⭐⭐ |
| `AndroidManifest.xml` | ثبت اپ به‌عنوان HOME (لانچر) + LEANBACK_LAUNCHER، نسخه، مجوزها، `<queries>` برای دیدن اپ‌های نصب‌شده | ⭐⭐⭐ |
| `build.sh` | بیلد بدون Gradle: کامپایل با `javac --release 8` → `d8` → `aapt2 link` با `-A assets` → `zipalign` → ساخت keystore محلی و `apksigner` | ⭐⭐ |
| `assets/background.png` | تصویر والپیپر حالت روشن (1671×941). اگر حذف/خراب شود، اپ بک‌گراند گرادیانی رزرو رسم می‌کند | ⭐⭐ |
| `README.md` | توضیحات پروژه، اسکرین‌شات‌ها، دستور نصب با ADB، حریم خصوصی | ⭐ |
| `LICENSE` | MIT — کد و مستندات آزاد؛ والپیپر و اسکرین‌شات‌ها خارج از مجوز | ❌ |
| `docs/images/*.webp` | سه اسکرین‌شات README (هوم / سرچ / Quick Settings) | ❌ |
| `.gitignore` | نادیده‌گرفتن `build/` و `*.png`/`*.mp4` در ریشه | ❌ |

> ⚠️ `*.png` در gitignore هست؛ پس `assets/background.png` با `git add -f` اضافه شده. اگه والپیپر جدید گذاشتی حواست به `-f` باشه.

---

## 🏗 ساختار `MainActivity.java` — بخش‌به‌بخش

### ۱) سطح Activity (خط ~25 تا 99)

| خط | عضو | کار |
|---|---|---|
| 25 | `class MainActivity extends Activity` | Activity اصلی و تنها |
| 26-27 | `List<App> apps` / `List<String> favorites` | لیست اپ‌های نصب‌شده / پکیج‌های علاقه‌مندی |
| 31 | `static class App` | مدل اپ: `label`, `pkg`, `icon` (Drawable), `launch` (Intent) |
| 43 | `onCreate()` | لود `SharedPreferences` («nava»)، ساخت `Home`، `setContentView`، Immersive fullscreen |
| 54 | `onResume()` | **اسکن اپ‌های نصب‌شده**: کوئری `LEANBACK_LAUNCHER` + `LAUNCHER`، حذف خود اپ و `com.gathin.tvhome`، حذف تکراری‌ها با `seen` |
| 74 | `onNewIntent()` | برگشت به صفحهٔ هوم وقتی لانچر دوباره باز می‌شود (دکمهٔ Home) |
| 81 | `sortApps()` | ترتیب: علاقه‌مندی‌ها → لیست ثابت ترجیحی (`preferred`: نتفلیکس، هولو، پرایم، دیزنی، ...، یوتیوب) → الفبایی |
| 93 | `open(Intent)` | اجرای ایمن اپ؛ در صورت نبودن → Toast «This action is unavailable on this TV» |
| 1132 | `onKeyDown()` | دکمه‌های ریموت → `home.handle(code)` |
| 1137 | `onBackPressed()` | بک → همان `handle(KEYCODE_BACK)` |

### ۲) کلاس داخلی `Home extends View` (خط 101 تا 1130)

#### چرخهٔ عمر و تم
| خط | عضو | کار |
|---|---|---|
| 205 | `Home()` سازنده | focusable + `requestFocus()` |
| 211/217/222 | `onAttached/onWindowVisibility/onDetached` | شروع/توقف تیک ساعت (هر ۱۵ ثانیه، خط 172) و پول‌کردن ولوم |
| 229-232 | `color() / fg() / secondary() / accent()` | پالت رنگ بر اساس حالت روشن/تیره |
| 299 | **`onDraw()`** | کل رندر: مقیاس‌بندی 1100×619 روی صفحه، بک‌گراند، صفحهٔ فعال، بلور پشتِ سرچ (فقط API 31+ با `RenderNode`) |
| 343 | `drawAppearanceTransition()` | فید ۲۶۰ms موقع سوییچ لایت/دارک (اسنپ‌شات قبلی محو می‌شود) |
| 357 | `toggleAppearance()` | تغییر `dark` + ذخیره در prefs + انیمیشن |

#### بک‌گراند و افکت‌ها
| خط | عضو | کار |
|---|---|---|
| 395 | `background()` | ترکیب (blend) دو بک‌گراند بر اساس پالت لایت/دارک |
| 418 | `backdrop(key)` | key=0 → `assets/background.png`؛ در غیر این صورت گرادیان + «ابریشم» با `curve()` ها رسم می‌شود |
| 462 | `curve()` | رسم منحنی‌های تزئینی موجی |
| 264/289 | `movingFocus() / drawMovingFocus()` | انیمیشن مستطیل فوکوس که بین آیتم‌ها سُر می‌خورد (group-based) |

#### صفحهٔ هوم (screen 0)
| خط | عضو | کار |
|---|---|---|
| 473/500 | `drawNavigation()` / `drawNavIcon()` | نوار بالای صفحه: تب‌های Home / Store / Search / Settings با آیکون‌های دستی |
| 533 | `drawHome()` | اصلی‌ترین متد رندر هوم: ساعت، نویگیشن، Hero اپ، دکمهٔ Open و Favorites، ردیف افقی اپ‌ها (با `APP_PITCH = 117f` و اسکرول انیمیشنی)، پیل اعلان |
| 583 | `drawHero()` | بخش بزرگ بالا: دسته‌بندی، اسم اپ (فونت ۴۶)، ریجن، توضیح، آیکون ۲۱۸px |
| 650 | `drawIcon()` | رسم آیکون اپ با سایه و گوشهٔ گرد |
| 679 | `button()` | دکمهٔ متن (Open / Add to favorites) |
| 631/638/646 | `category() / description() / shorten()` | متن‌های توصیفی هاردکدشده بر اساس پکیج (نتفلیکس/دیزنی/پرایم/یوتیوب) |
| 975 | `updateAppScroll()` | اسکرول نرم ردیف اپ‌ها (۱۶۰ms) وقتی از ۸ اپ رد شد |

#### صفحهٔ استور (screen 3)
| خط | عضو | کار |
|---|---|---|
| 597 | `drawStore()` | گرید تمام اپ‌ها، ۹ ستون × ۲ ردیف در هر صفحه (۱۸ تایی)، هدر با اطلاعات اپ انتخاب‌شده، دکمهٔ «Google Play» پایین |

#### صفحهٔ جستجو (screen 1)
| خط | عضو | کار |
|---|---|---|
| 699/704/710/770 | `searchPanel / actionKeyX / drawSearch / drawSearchBadge` | پنل جستجو + کیبورد دستی |
| 686 | `matches()` | فیلتر اپ‌ها بر اساس query (+ پر کردن با اپ‌های MOVIES & TV تا ۳ نتیجه) |
| 123 | `keyboards[][]` | **سه چیدمان کیبورد:** انگلیسی QWERTY، روسی (йцукен)، نمادها |
| 1031 | `searchKey()` | ناوبری کیبورد: ردیف 0 = نتایج، ردیف 1-4 = کلیدها، ردیف 5 = Caps/Mode/Space/Back/Enter. ردیف «بعدی» در نتایج → جستجوی وب گوگل؛ برای یوتیوب → جستجوی داخل یوتیوب |

#### صفحهٔ تنظیمات / Quick Settings (screen 2)
| خط | عضو | کار |
|---|---|---|
| 815 | `drawSettings()` | پنل سمت راست (`x=756`) با ساعت، ۱۰ کاشی ۲ ستونی + نوار ولوم پایین |
| 871 | `drawSettingIcon()` + 933 `iconPath()` | آیکون‌های خطی دستی کاشی‌ها |
| 801/809 | `networkStatus() / quickValues()` | وضعیت Wi-Fi/Ethernet و مقادیر زیرنویس کاشی‌ها |
| 1070 | `settingsKey()` | رفتار هر کاشی — جدول زیر |
| 138-170 | `readVolumePercent / updateVolume / pollVolume / watchVolume` | سینک زندهٔ ولوم از `AudioManager` (پول هر ۱۰۰ms فقط وقتی screen==2) |

**کاشی‌های تنظیمات (index → کار):**
`0` Wi-Fi → `ACTION_WIFI_SETTINGS` | `1` Region → دیالوگ انتخاب کشور (`regions[]` خط 181: US / UAE / UK) | `2` Language → `ACTION_LOCALE_SETTINGS` | `3` Appearance → تاگل دارک | `4` Cursor → `ACTION_ACCESSIBILITY_SETTINGS` | `5` Screensaver → دیالوگ (پیش‌نمایش ساعت / تنظیمات Dream) | `6` Playlist → دیالوگ ورود URL | `7` Sound → `ACTION_SOUND_SETTINGS` | `8` About → دیالوگ نسخه | `9` Power → پیام راهنما | `10` (quick==10) نوار ولوم ←/→

#### ساعت بیکار (Screensaver preview، screen 4)
| خط | عضو | کار |
|---|---|---|
| 625 | `drawIdleClock()` | ساعت بزرگ با تاریخ — همیشه روی تم تیره |

#### ورودی و ناوبری
| خط | عضو | کار |
|---|---|---|
| 940 | **`handle(int code)`** | نقشهٔ D-pad: جهت‌ها → x/y، OK = `DPAD_CENTER`/`ENTER`/`BUTTON_A`، BACK → بستن صفحه/برگشت. بر اساس `screen` به `homeKey`/`searchKey`/`settingsKey`/منطق استور می‌رود |
| 995 | `homeKey()` | ناوبری هوم با state ها: `zone` (0=تب‌ها، 1=دکمه‌ها، 2=ردیف اپ)، `nav`, `action`, `selected` |
| 386 | `showScreen(next)` | تعویض صفحه با انیمیشن ورود + ریست فوکوس |
| 1111 | `editPlaylist()` | دیالوگ `EditText` برای URL پلی‌لیست (اعتبارسنجی http/https و ذخیره در prefs) |

---

## 🔢 state ها را بشناس

| فیلد | مقادیر | معنی |
|---|---|---|
| `screen` | 0=هوم، 1=سرچ، 2=تنظیمات، 3=استور، 4=ساعت بیکار، **5=مدیریت اپ‌ها** | صفحهٔ فعال |
| `zone` | 0=نوار تب‌ها، 1=دکمه‌های Open/Fav، 2=ردیف اپ‌ها | فوکوس در هوم |
| `nav` | 0-4 | تب انتخاب‌شده (Home/Store/Search/Settings/**Apps**) |
| `manageSelected` / `manageAction` | ایندکس اپ در گرید ۱۰ ستونی / دکمهٔ اکشن ۰-۴ | فوکوس در صفحهٔ مدیریت اپ‌ها |
| `action` | 0=Open، 1=Favorite | دکمهٔ انتخاب‌شده |
| `row` | -1=بستن، 0=نتایج، 1-4=ردیف کیبورد، 5=نوار اکشن | فوکوس در سرچ |
| `keyboardMode` | 0=EN، 1=RU، 2=SYM، 3=FA | چیدمان کیبورد (با دکمهٔ MODE چرخه می‌شود) |
| `quick` | 0-9=کاشی‌ها، 10=نوار ولوم | فوکوس در تنظیمات |
| `storeSelected` / `storeMarket` | ایندکس اپ / روی دکمهٔ Google Play | فوکوس در استور |

## 💾 دیتای ذخیره‌شده (SharedPreferences «nava»)
| کلید | نوع | پیش‌فرض |
|---|---|---|
| `dark` | boolean | false (تم روشن) |
| `region` | int (ایندکس `regions[]`) | 0 = United States |
| `playlist` | String (URL) | خالی |
| `favorites` | String (پکیج‌ها با `,`) | خالی |

## 🎨 ثابت‌های طراحی/چیدمان مهم
- دستگاه مختصات مجازی: **1100 × 619** (خط 301: `scale = min(w/1100, h/619)`) — هر مختصاتی که می‌خوای بدی در همین سیستم است.
- `APP_PITCH = 117f` فاصلهٔ افقی کارت‌های اپ؛ آیکون پایه ۹۸px + ۱۰px رشد هنگام فوکوس.
- آیکون Hero: `(774, 98)` اندازهٔ ۲۱۸ (خط 583 به بعد).
- پنل تنظیمات: `x=756, y=18, w=319, h=582`؛ کاشی‌ها `134×57` با گام `143×64`.
- رنگ‌ها: دارک bg `#17182A` / لایت `#E7E4F5` / fg دارک `#F1F1FC` لایت `#1D202D` / accent دارک `#AFB9FF` لایت `#444EC3`.
- فونت‌ها: فقط فونت سیستم (`sans-serif`, `sans-serif-medium`, `sans-serif-light`, `bold`).

---

## 🆕 نسخهٔ 1.3.0 — خلاصهٔ فنی
- تب `Apps` پنجم در `tabs[]`؛ نوار ناوبری پهن‌تر شد (۳۳۷ تا ۷۶۳، ۵ تب × ۸۴).
- `App` حالا فیلد `system` دارد (`FLAG_SYSTEM` در `onResume`).
- کاشی Sound دیگر Settings باز نمی‌کند: `quick=10` فوکوس را روی نوار ولوم می‌برد؛ زیرنویس کاشی درصد ولوم زنده است.
- `drawManage()` (1.3.1): دکمه‌ها y=236، x=69+i*193 و عرض 181 (کل ردیف 1049px — همه داخل صفحه)؛ گرید **۹ ستونی** دو ردیفی (آیکون ۹۰px) دقیقاً مثل Store. `manageZone`: 0=نوار دکمه‌ها، 1=گرید. ←/→ در هر دو حالت کار می‌کند، ↓ از پنل به گرید می‌رود، ↑ از ردیف اول گرید به پنل برمی‌گردد، OK روی اپ به پنل برمی‌گردد.
- `wipe()` روی مسیرهای `/data/data/<pkg>/{cache,code_cache,shared_prefs,databases,files}` تلاش می‌کند؛ در صورت عدم دسترسی، `storageFallback()` دیالوگ + دکمهٔ «Open App info» می‌دهد. Uninstall از `ACTION_UNINSTALL_PACKAGE` (دیالوگ سیستم) با fallback به App info.
- کیبورد: `keyboards[3]` = فارسی؛ دکمهٔ MODE با `%keyboards.length` می‌چرخد؛ `<<` دو کاراکتر آخر را پاک می‌کند.
- `build.sh` با `-encoding UTF-8` (سورس دیگر ASCII خالص نیست).

---

# 🐛 BUG LOG — باگ‌های دیباگ‌شده (دفعهٔ بعد تکرار نکن!)

> این بخش «حافظهٔ درد» پروژه است. قبل از هر تغییر، این را بخوان. هر باگ جدید هم باید همین‌جا اضافه شود.

## 🔴 باگ‌های انیمیشن (دیباگ سنگین 1.4.3)

| # | باگ | چرا رخ داد | رفع | درس |
|---|---|---|---|---|
| A1 | **Fade-out صفحهٔ قبلی واقعاً fade نبود** | `canvas.saveLayerAlpha` استفاده نشده بود؛ فقط `translate` با ضریب (1-fade) → هرگز آلفا اعمال نشد | `saveLayerAlpha` واقعی دور هر exiting screen | هر «fade» = saveLayerAlpha حتماً |
| A2 | **تداخل Home با صفحهٔ جدید** | هنگام ورود تنظیمات/استور، `screenFrom==0` هم drawHome می‌شد → Home روی صفحهٔ جدید می‌لغزید | قاعده: `leaving` فقط برای screenFrom ∈ {1,2,3,5} | screen 0 هرگز به عنوان exiting رسم نشود (بک‌دراپ است، نه صفحهٔ گذرا) |
| A3 | **پالس اجرای اپ نامرئی** | `canvas.scale` + `rect` با رنگ `#00000000` کاملاً شفاف → هیچ پیکسلی تغییر نمی‌کرد | scrim واقعی با آلفای ۳۴→۰ در ۱۳۰ms | هر افکت باید حداقل یک پیکسل قابل مشاهده داشته باشد |
| A4 | **پیل اعلان پاپ نمی‌شد** | فقط ناپدید می‌شد؛ fade-in/out نداشت | `saveLayerAlpha` در ۳۰۰ms آخر + `postInvalidateOnAnimation` | هر «مدتی نمایش» نیاز به انیمیشن پایان دارد |
| A5 | **ورود صفحه بدون آلفا** | فقط slide بود؛ در ۱۹۰ms صفحه ناگهان ظاهر می‌شد | slide + saveLayerAlpha هم‌زمان | ورود = حرکت + آلفا |
| A6 | **z-order کراس‌فید** | incoming زیر backdrop رندر می‌شد | ترتیب: ۱) backdrop ۲) outgoing ۳) incoming | ترتیب لایه‌ها را صریح بنویس |

**قاعدهٔ کلی:** در Canvas بدون `saveLayerAlpha` هیچ آلفایی روی گروهی از ترسیم‌ها اعمال نمی‌شود؛ `paint.setAlpha` فقط روی یک draw (متن/مستطیل) اثر دارد.

## 🔴 باگ‌های مکانیزم (دیباگ 1.4.4 — کیبورد + منبع حقیقت)

| # | باگ | چرا رخ داد | رفع | درس |
|---|---|---|---|---|
| D1 | **DOWN از نوار اکشن کیبورد (row=5) بی‌نهایت ادامه داشت** | هیچ گاردی برای `row==5 && y==1` نبود → `row=6` (ردیف ناموجود) و هایلایت بیرون پنل | ناوبری عمودی بازنویسی شد: 0↕، -1↕، 1..4↕، 5↕ — هر گذار صریح | **هر ردیف باید هر دو جهتش تعریف شود** — هیچ «else» آزاد نگذار |
| D2 | **چپ/راست به «کلید نامرئی» می‌رسید** | `key=clamp(key+x, 9)` ثابت بود ولی ردیف‌های FA/SYM کمتر از ۱۰ کلید دارند (۸ و ۹) | `rowKeyMax()` بر اساس طول واقعی ردیف + کلمپ بعد از تغییر mode | مرز افقی = طول ردیف، نه عدد ثابت |
| D3 | **🔴 اقدامات صفحهٔ Apps روی اپ اشتباه اجرا می‌شد** | `runManageAction` از `current()` (انتخابِ Home) می‌خواند ولی صفحه از `manageSelected` رسم می‌شد | `manageApp()` تنها منبع حقیقت؛ هم render هم action از آن | **یک منبع حقیقت برای هر صفحه** — render و action هرگز از دو state جدا نخوانند |
| D4 | **چپ/راست در گرید Store/Apps به ردیف بعدی نشت می‌کرد** | جمع سادهٔ index بدون آگاهی از ردیف | حرکت افقی فقط داخل `[rowStart, rowStart+columns)` | در گرید، افقی ≠ جمع جبری |
| D5 | `nav`, `row`, `key`, `result` بعد از onNewIntent stale می‌ماندند | ریست ناقص | همه در `onNewIntent` ری‌ست می‌شوند | onNewIntent = تابع reset کامل UI |
| D6 | نسخه در ۳ نقطه هاردکد (دوباره!) | فراموشی | `VERSION_NAME` تک‌منبع شد | هرگز رشتهٔ نسخه ننویس؛ از ثابت بخوان |

## 🔴 باگ‌های منطقی (دیباگ 1.4.2)

| # | باگ | رفع |
|---|---|---|
| B1 | کرش Store وقتی `storeSelected` بعد از تغییر لیست اپ‌ها خارج از محدوده می‌شد | کلamp در `onResume` |
| B2 | زنجیرهٔ `tick` با فعال شدن اسکرین‌سیور می‌مرد و ساعت یخ می‌زد | `return` → if/else |
| B3 | `result` جستجو بعد از پاک‌کردن حروف بزرگ‌تر از نتایج می‌ماند | گارد `result>matches().size()` |
| B4 | MENU تایمر بیکاری را ریست نمی‌کرد | `lastInteraction` در onKeyDown |
| B5 | صفحهٔ Apps: دکمه‌ها بیرون از 1100px بودند (x تا 1190) | عرض 181 × 5 از x=69 → تا 1022 |
| B6 | `manageAction` بعد از برگشت از گرید stale می‌ماند → Uninstall دوباره fired می‌شد | ریست در `manageKey` |
| B7 | BACK روی Home صفحه را بی‌دلیل ری‌ست می‌کرد | شرط `screen != 0` |

## 🟡 باگ‌های UX/طراحی (1.3.x)

| # | باگ | رفع |
|---|---|---|
| C1 | گرید Apps چپ/راست نداشت | columns=9 با clamp |
| C2 | `manageZone` نبود → فوکوس بین دکمه/گرید قاطی می‌شد | دو ناحیهٔ صریح، ↑/↓ جابه‌جا می‌کند |
| C3 | نسخه در ۳ اکانت هاردکد می‌شد و از هم عقب می‌ماندند | همیشه ۳ جا را با هم آپدیت کن: manifest + quickValues + About + footer |

## 🔴 باگ‌های مکانیزم (دیباگ 1.4.5 — ورودی‌های سریع، Paint، MIME، کش)

| # | باگ | چرا رخ داد | رفع | درس |
|---|---|---|---|---|
| E1 | **دو-بار باز شدن اپ** | دو OK سریع → دو `postDelayed` صف می‌شد | `launchIntent` به‌عنوان قفل + `cancelLaunch()` | هر عمل async باید idempotent/قفل‌دار باشد |
| E2 | **OK روی جستجوی خالی → گوگل با q= خالی** | بدون گارد | `toast("Type something to search")` | ورودی خالی = عمل نکردن + اطلاع‌دادن |
| E3 | **BACK اپ را «کنسل» نمی‌کرد** | launch در صف می‌ماند | BACK → `cancelLaunch` | BACK باید همهٔ کارهای معلق را هم لغو کند |
| E4 | **tick بعد از re-attach دوباره صف می‌شد** | `post` بدون `removeCallbacks` | remove قبل از post | هر زنجیرهٔ تکرارشونده = یک منبع |
| E5 | **ردیف «جستجوی وب» با ۳ نتیجه حذف می‌شد** | کپ اشتباه `i<3` که خودم گذاشته بودم | `rowCount = min(4, ...)` | کپ ردیف‌ها باید با منطق ماشین‌حالت هم‌خوان باشد |
| E6 | **Paint آلوده بین draw ها** | shader/alpha بعد از drawهای ویژه ری‌ست نمی‌شد؛ `rect()` و `text()` هر دو ارث‌بری می‌کردند | `setShader(null)+setAlpha(255)+setStyle(FILL)` داخل primitives | primitive ها همیشه در وضعیت تمیز شروع کنند |
| E7 | **MIME پلی‌لیست اشتباه** | `video/*` برای M3U خیلی سخت‌گیرانه بود | زنجیرهٔ `x-mpegURL → vnd.apple.mpegurl → video/* → */*` | Intent های بیرونی همیشه fallback زنجیره‌ای |
| E8 | **دیکد مجدد همهٔ آیکون‌ها در هر onResume** | `loadIcon` در حلقه | `iconCache` بر اساس pkg | هر چیز سنگین در resume → کش |

## 🔑 قاعدهٔ کلید امضا (UPDATE SAFETY) — حیاتی

| موضوع | قانون |
|---|---|
| **کلید امضا** | همیشه در `signing/nava.keystore` (خارج از `build/`). هرگز بازسازی نشود. |
| **اثر انگشت ثابت** | `SHA-256: 09:93:2B:B0:...:25:DD:63` — بعد از هر بیلد با `apksigner verify --print-certs` چک شود |
| **بکاپ** | آرشیو: `/home/user/nava-signing-backup.tar.xz` (شامل keystore + رمزها) |
| **آپدیت بدون حذف** | فقط وقتی کار می‌کند که APK جدید با **همین** کلید امضا شود و `versionCode` بزرگ‌تر باشد |
| **رلیز رسمی بالا** | اگر نسخهٔ رسمی نویسندهٔ اصلی نصب باشد، آپدیت ما ممکن نیست (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`) — یک‌بار باید `adb uninstall` شود |
| **هر بیلد** | `versionCode` در AndroidManifest یک واحد بالا برود، وگرنه اندروید آپدیت را نمی‌پذیرد |

> `build.sh` حالا خودش مرحلهٔ مهاجرت انجام می‌دهد: اگر `build/nava.keystore` قدیمی وجود داشته باشد آن را به `signing/` منتقل می‌کند تا زنجیرهٔ آپدیت قطع نشود.

## 📋 چک‌لیست قبل از هر بیلد (اجباری)

1. `javac --release 8 -encoding UTF-8` بدون error (warnings فقط deprecation مجاز)
2. هیچ رشتهٔ فارسی در سورس بدون UTF-8 (build.sh حالا `-encoding UTF-8` دارد)
3. هر انیمیشن جدید: حداقل یک `saveLayerAlpha`/pixel change + `postInvalidateOnAnimation`
4. هر لیست جدید: کلمپ در `onResume` + گارد index قبل از `apps.get`
5. هندسه: هیچ x+w > 1100 و y+h > 619
6. اکشن‌ها: `actionNames.length` == `actionLabels().length`
7. بعد از ساخت: `apksigner verify` + grep نسخه در DEX

## 🚀 بیلد و نصب

```sh
./build.sh        # خروجی: build/nava-tv.apk (کلید محلی در build/nava.keystore ساخته می‌شود)
adb install -r build/nava-tv.apk
adb shell cmd package set-home-activity --user 0 tv.nava.home/.MainActivity
```

پیش‌نیاز ساختار پوشهٔ `NAVA_BUILD_TOOLS` (پیش‌فرض `~/.local/share/nava-build`): `jdk-21/bin/`، `android-34/android.jar`، `android-14/{aapt2,apksigner,zipalign}`، `r8.jar`.

> APK بیلد محلی با کلید خودت امضا می‌شود و نمی‌تواند روی نسخهٔ ریلیز رسمی آپدیت شود (و برعکس).

---

## ⚠️ نکات مهم / دام‌ها (gotchas)

1. **همه‌چیز در یک فایل است.** هر تغییری (UI، رفتار، تنظیمات) تقریباً همیشه داخل `MainActivity.java` انجام می‌شود؛ فایل جدید فقط اگر بخواهیم کد را Refactor کنیم معنا دارد.
2. **نسخه در دو جا هاردکد شده:** `AndroidManifest.xml` و متن «1.2.1» در `drawSettings()` (خط ~865) و دیالوگ About (خط ~1100). هر دو را با هم آپدیت کن.
3. **محدودیت پلتفرم — مهم:** لانچر عادی نمی‌تواند حافظهٔ اپ دیگر را «حتماً» پاک کند یا Wi-Fi/زبان کل سیستم را عوض کند. کد این کارها را اول مستقیم امتحان می‌کند و در صورت رد شدن، خودش کاربر را به صفحهٔ رسمی سیستم می‌برد (fallback) — این رفتار عمدی است، نه باگ.
4. **پلی‌لیست IPTV فقط ذخیره می‌شود** — در هیچ‌جای کد خوانده/استفاده نمی‌شود (فیچر نیمه‌کاره). اگر بخواهیم واقعاً کار کند باید: مجوز `INTERNET`، پلیر/ExoPlayer و پارس M3U اضافه شود.
4. **بلور پشت سرچ فقط API 31+** و روی سخت‌افزار؛ وگرنه fallback ساده.
6. **افزودن اپ جدید به `preferred`** (خط 81) → ترتیب اولویت لیست. حذف اپ‌های خاص از هوم → لیست blocked در `onResume()` (الان فقط خود اپ و `com.gathin.tvhome`).
7. **کیبورد فارسی دارد (FA)** ولی UI خود لانچر انگلیسی/RTL-نشده است؛ برای فارسی‌کردن کل UI باید همهٔ متن‌ها به یک مپ رشته منتقل شوند.
7. `regions[]` فقط ۳ کشور دارد (خط 181). برای ایران/کشور دیگر → آرایه + (شاید) منطق جدید.
8. **تست بدون TV:** هیچ Tooling تستی ندارد؛ تست یعنی بیلد + نصب روی دستگاه/شبیه‌ساز Android TV.
9. `gitignore` الگوی `*.png` دارد؛ فایل تصویری جدید در assets را با `git add -f` کامیت کن.
10. تغییر `versionCode` در منیفست را فراموش نکن، وگرنه آپدیت روی اپ نصب‌شده رد می‌شود.

---

## 🧭 «برای فلان تغییر، کجا را باید دست زد؟» (cheat sheet)

| می‌خواهی... | برو سراغ |
|---|---|
| افزودن یک کاشی جدید به Quick Settings | `tiles[]` + آرایهٔ `values` در `quickValues()` + یک `case` در `settingsKey()` + آیکون در `drawSettingIcon()` |
| تغییر رفتار Wi-Fi | `openWiFi()` — اول `Settings.Panel.ACTION_WIFI`، بعد `ACTION_INTERNET_CONNECTIVITY`، آخرش `ACTION_WIFI_SETTINGS` |
| دست بردن در صفحهٔ مدیریت اپ‌ها | `drawManage()` (رندر: اکشن‌بار + گرید ۱۰×۲)، `manageKey()` (ورودی)، `runManageAction()`، `clearCache()/clearAllData()/wipe()/storageFallback()`، `confirmUninstall()/uninstall()` |
| تغییر چیدمان کیبورد یا اضافه‌کردن زبان | `keyboards[][]` (الان ۴: EN/RU/SYM/FA) + `keyboardNames[]` + دکمهٔ MODE در `searchKey()` (چرخهٔ `%keyboards.length`) |
| تغییر والپیپر | فقط `assets/background.png` را عوض کن |
| تغییر رنگ‌ها/تم | `fg/secondary/accent` (خط 229) و ثابت‌های hex در `background()` و `drawSettings()` |
| تغییر نام یا ترتیب تب‌ها | `tabs[]` (خط 118) + `drawNavigation()` + منطق `nav` در `homeKey()` |
| افزودن چینش جدید کیبورد (مثلاً فارسی) | `keyboards[]` (خط 123) + `keyboardMode` در `searchKey()` (خط 1031) + دکمهٔ MODE |
| تغییر رفتار OK روی اپ در هوم | `homeKey()` بخش `ok` (خط ~1010) |
| تغییر متن‌های توصیفی اپ‌ها | `category()` و `description()` (خط 631/638) |
| فعال‌کردن واقعی IPTV | نیاز به کد جدید: `INTERNET` در منیفست + پلیر + پارس M3U (از `editPlaylist()` و prefs `playlist` شروع کن) |
| تغییر صفحهٔ اسکرین‌سیور/ساعت | `drawIdleClock()` (خط 625) و `clockReturnScreen` |
| آپدیت نسخه | منیفست + خط ~865 + دیالوگ About |

---

## 🔄 پروتکل کاری پیشنهادی با ایجنت

1. تغییر خواسته‌شده را به یکی از ردیف‌های cheat sheet بالا نگاشت کن.
2. قبل از ادیت، محدودهٔ خطوط تابع مربوطه در `MainActivity.java` را دوباره بخوان (چون فایل بزرگ است، context کامل تابع مهم است).
3. بعد از هر تغییر: `./build.sh` (اگر SDK در محیط بود) یا حداقل `javac --release 8` با یک stub از `android.jar` برای چک سینتکس.
4. اگر تغییر UI است، یک اسکرین‌شات/پیش‌نمایش یا توضیح مختصات بده تا قابل تست روی TV باشد.
5. تغییرات وابسته را با هم انجام بده (مثلاً نسخه در ۲ جا، یا tile + case + value).
