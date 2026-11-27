# خريطة معمارية وهيكلية تطبيق Captain Tools (Project Architecture Map)

يوضح هذا المستند الهيكلية الهندسية الحقيقية لتطبيق Captain Tools، وكيفية تدفق البيانات بين الطبقات المختلفة لضمان الفهم الشامل قبل إجراء أي تعديل برمي.

---

## 1. الهيكل العام للطبقات (Layered Architecture)

يتبع التطبيق نمطاً قريباً من الـ MVVM النظيف، وينقسم إلى الطبقات التالية:

```mermaid
graph TD
    UI[طبقة الواجهات: Activities / Fragments] --> VM[طبقة إدارة الحالة: ViewModels]
    VM --> Repos[طبقة البيانات: Repositories]
    Repos --> DB[قاعدة البيانات المحلية: Room DB]
    Repos --> Storage[نظام الملفات: Android File System / Shizuku]
    Repos --> Engines[المحركات العميقة: ArchiveEngine / Smali / Dex]
```

---

## 2. تفصيل المكونات الأساسية (Core Sub-systems)

### أ. مستكشف وإدارة الملفات (File Explorer Sub-system)
- **واجهة العرض:** `FileFragment` تعرض الملفات المحلية أو داخل الأرشيف بناءً على لوحات مستقلة (Panes).
- **إدارة الحالة:** `FilePaneViewModel` يقوم بالتحميل التدريجي للملفات (Chunked Loading) لتجنب تجمد الشاشة في المجلدات الضخمة، ويتحكم بـ Cache ملفات الـ ZIP عبر `invalidateZipCache`.
- **منفذ العمليات:** `FileOperationManager` يمثل الجسر الموحد لتنفيذ عمليات الحذف والنقل والنسخ، بالتنسيق مع المستودع الرئيسي `FileRepository`.

### ب. نظام التعديل والمحرر الموحد (Editor Sub-system)
- **المحرر المعتمد:** `TextEditorActivityV2.kt` بالاشتراك مع `EditorFragment.kt`.
- **محرك التلوين:** `CaptainSyntaxHub` يقوم بتحليل صيغة الملف وجلب الـ Language Engine المناسب:
    - `SmaliLanguage`: يحلل أكواد الـ Smali باستخدام تعبيرات نمطية صناعية فائقة الأداء.
    - `XmlLanguage`: مسؤول عن ملفات الموارد والتخطيطات.
    - `JsonLanguage`: يقوم بتحميل قواعد تلوين ديناميكية من الـ Assets.
- **إدارة المحتوى:** `EditorViewModel` يحفظ محتوى الملفات المفتوحة داخل `contentCache` في الذاكرة لمنع فقدان البيانات أثناء التنقل بين التبويبات، مع نظام حفظ تلقائي ذكي (Debounced Auto-save).

### ج. نظام الأمان والتحقق من النزاهة (Security & Integrity Sub-system)
- **إدارة النزاهة:** يتم التحقق من سلامة البيئة التشغيلية وحزم التثبيت عبر `IntegrityStateManager.kt` ومحرك C++ النواة في `zcore.cpp`.
- **الخزنة المشفرة (Encrypted Vault):** حماية وتشفير الملفات الحساسة باستخدام خوارزمية AES-256 GCM المعتمدة في `VaultManager`.
- **بيئة مفتوحة المصدر (Community-Friendly):** يدعم النظام تواقيع وبناءات المجتمع البرمجي بحرية تامة دون قيود احتكارية.

---

## 3. صلاحيات النظام والتكامل العميق (System Integration)
- **التكامل مع Shizuku:** يتم عبر `ShizukuManager` للوصول إلى المجلدات المقيدة مثل مجلدات `Android/data` و `Android/obb` على الإصدارات الحديثة للأندرويد دون الحاجة لصلاحيات الروت بالكامل.
- **إدارة التخزين الحساسة:** يستعين التطبيق بصلاحية `MANAGE_EXTERNAL_STORAGE` للحصول على وصول عارم وشامل لكافة الملفات لضمان عمل أدوات التنظيف ومستكشف الملفات بكفاءة.

---

## 4. إعدادات نسخة النشر وتفعيل التعتيم (Release Build Configuration & R8 Minification Safeguards)
لضمان نجاح بناء نسخة النشر (`Release Build`) مع تفعيل التعتيم والتقليص (`isMinifyEnabled = true`) دون تعطل ميزات الهندسة العكسية (مثل تعديل المانفست، التعديل السريع، وتوقيع التطبيقات):
1. **حماية ملفات خدمات التشفير (META-INF SPI):**
   - يجب دائماً الحفاظ على قاعدة الدمج في `app/build.gradle.kts` ضمن `packaging.resources`:
     ```kotlin
     merges += "META-INF/services/**"
     merges += "META-INF/*.kotlin_module"
     ```
   - هذا يمنع أندرويد من حذف ملفات تسجيل مزودات التشفير الضرورية لعمل خوارزميات التوقيع والتشفير (`BouncyCastle` و `apksig`).
2. **حماية الانعكاس ومحركات البايت كود والمانفست:**
   - الحفاظ على قواعد `-keep` في `proguard-rules.pro` لكل من `com.reandroid.**`, `com.android.apksig.**`, `org.bouncycastle.**`, وحزمة الـ AXML الخاصة بالمانفست مثل `com.apk.**` ووارثي `Chunk`:
     ```pro
     -keep class com.apk.** { *; }
     -keep class * extends com.apk.axml.utils.Chunk { *; }
     ```
   - هذا يمنع R8 من إزالة سمات الأنواع العامة (`Signature` / `ParameterizedType`) التي تعتمد عليها كلاسات قراءة وتعديل المانفست عبر الانعكاس (Reflection)، مع تفعيل `-dontoptimize`.


