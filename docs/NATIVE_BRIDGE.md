# خريطة الجسر البرمجي (JNI/Native Architecture)

هذا الملف يربط بين واجهات الـ Java/Kotlin في طبقة الـ `core` وبين التنفيذ الفعلي في طبقة الـ `C++ (JNI)`.

## 1. المحرك الرئيسي: `zcore.so`
**Java Class:** `io.captain.tools.core.NativeEngine`
**C++ Files:** `src/main/cpp/zcore.cpp`, `src/main/cpp/zcore_archive.cpp`, `src/main/cpp/search_engine.cpp`

| Java Method (NativeEngine) | C++ Function (JNI) | CPP File | الوظيفة |
| :--- | :--- | :--- | :--- |
| `nativeFastZipAlign` | `Java_io_captain_tools_core_NativeEngine_nativeFastZipAlign` | `zcore.cpp` | محاذاة الـ APK (4-byte alignment). |
| `nativeWriteDexFast` | `Java_io_captain_tools_core_NativeEngine_nativeWriteDexFast` | `zcore.cpp` | كتابة ملفات DEX سريعة عبر Mmap. |
| `nativeSurgicalUpdate` | `Java_io_captain_tools_core_NativeEngine_nativeSurgicalUpdate` | `zcore_archive.cpp` | تحديث ملف معين داخل ZIP/APK جراحياً. |
| `nativeDexSearch` | `Java_io_captain_tools_core_NativeEngine_nativeDexSearch` | `search_engine.cpp` | بحث سريع جداً داخل كود الـ DEX. |
| `nativeCompress7zAdvanced`| `Java_io_captain_tools_core_NativeEngine_nativeCompress7zAdvanced` | `7z/7z_bridge.cpp` | ضغط 7z عالي الأداء. |
| `verifyDistributedMesh` | `Java_io_captain_tools_core_NativeEngine_verifyDistributedMesh` | `zcore.cpp` | التحقق من نزاهة وبصمة التوقيع للبيئة التشغيلية. |
| `nativeInjectClass` | `Java_io_captain_tools_core_NativeEngine_nativeInjectClass` | `zcore.cpp` | حقن كلاس DEX مباشرة في ملف موجود. |

---

## 2. محرك البحث والتحليل: `DexParser`
**Java Class:** `io.captain.tools.core.DexParser`

| Java Method | C++ Function | الوظيفة |
| :--- | :--- | :--- |
| `nativeQuickSearch` | `Java_io_captain_tools_core_DexParser_nativeQuickSearch` | فحص سريع جداً لوجود نص داخل ملفات DEX. |

---

## 3. ملاحظات المزامنة (Sync Rules)
1.  **قاعدة التوقيع:** عند تعديل أي دالة `native` في Java، يجب تحديث اسم الدالة المقابلة في C++ باتباع نمط `Java_Package_Name_ClassName_MethodName`.
2.  **إدارة الذاكرة:** كود C++ يستخدم الـ `Mmap` للتعامل مع ملفات الـ DEX الكبيرة؛ لا تقم بإلغاء تخصيص الذاكرة يدوياً إذا كانت مرتبطة بـ `ByteBuffer` مرسل من Java.
3.  **دعم 16KB:** جميع تخصيصات الـ Buffers في `zcore.cpp` يجب أن تكون محاذاة لـ 16KB Page Sizes لضمان التوافق مع Android 15+.

---

## 4. المسارات الهامة في C++
- `src/main/cpp/7z/`: مكتبات ضغط 7z.
- `src/main/cpp/libarchive/`: مكتبة التعامل مع التنسيقات المتعددة (RAR, TAR).
- `src/main/cpp/CMakeLists.txt`: ملف بناء المحركات؛ أضف أي ملف `.cpp` جديد هنا ليتم تضمينه.
