# بروتوكول التنقل البيني (Navigation Flow Architecture)

هذا الملف يحدد كيفية التنقل بين الصفحات (Activities) والبيانات المطلوبة لكل عملية تنقل لضمان استقرار النظام.

## 1. محرك التحرير (Studio & Editors)

### [StudioActivity] -> [DexEditorActivity]
- **Extras:**
    - `dexPath`: مسار ملف الـ DEX المطلوب تعديله.
    - `packageName`: اسم حزمة التطبيق (اختياري للتحليل).

### [DexEditorActivity] -> [SmaliEditorActivity]
- **Extras:**
    - `dexPath`: مسار ملف الـ DEX.
    - `classDescriptor`: المسار البرمجي للكلاس (مثال: `Lio/captain/tools/MainActivity;`).
    - `targetLine`: (اختياري) رقم السطر للقفز إليه.
- **Result:**
    - `classDescriptor`: تأكيد الكلاس المعدل.
    - `smaliCode`: الكود الجديد بعد التعديل.

---

### [StudioActivity] -> [ArscEditorActivity]
- **Extras:**
    - `filePath`: مسار ملف الـ `resources.arsc`.
    - `originalPath`: المسار الأصلي للـ APK للرجوع إليه عند الحفظ.

---

## 2. إدارة الملفات والوسائط (Navigator & Media)

### [MainActivity] -> [ExplorerActivity] (الوضع الانتقائي)
- **Extras:**
    - `EXTRA_MODE`: يحدد الغرض (0: لاختيار مجلد، 1: لاختيار ملف).
    - `EXTRA_FILTER`: فلتر الامتدادات (مثال: `.apk`, `.zip`).
- **Result:**
    - `selected_path`: المسار الذي اختاره المستخدم.

---

### [MainActivity] -> [VideoViewerActivity]
- **Extras:**
    - `filePath`: مسار ملف الفيديو.
    - `current_index`: فهرس الفيديو في القائمة (للتمرير بنظام Reels).

---

## 3. ترسانة النظام (System Arsenal)

### [MainActivity] -> [AppDetailsActivity]
- **Extras:**
    - `EXTRA_APP_MODEL`: كائن `AppModel` يحتوي على بيانات التطبيق.
- **Functions inside:** يمكن فتح `AppOpsActivity` و `SsaidActivity` منها.

---

## 4. الخزنة (The Vault)

### [VaultLoginActivity] -> [VaultActivity]
- **Note:** لا يتم فتح `VaultActivity` إلا بعد نجاح التحقق في `VaultLoginActivity`.
- **Flow:** يتم تمرير "جلسة التشفير" عبر `VaultSessionManager` (وليس عبر Intent لحماية مفاتيح التشفير).

---

## 5. قواعد التنقل للـ AI
1.  **وراثة القاعدة:** تأكد دائماً من أن الصفحة الجديدة تستخدم `FileRouter` أو تتبع أنماط الـ `Intent` المذكورة أعلاه.
2.  **التحقق من الـ Null:** قبل استلام أي `Extra` في `onCreate` أو `onNewIntent` في الصفحة الهدف، يجب التحقق من عدم وجود قيم فارغة لمنع الـ `NullPointerException`.
3.  **تحديث الخريطة:** عند إضافة `Activity` جديدة أو تعديل الـ `Intent Extras` لصفحة موجودة، **يجب** تحديث هذا الملف فوراً.
