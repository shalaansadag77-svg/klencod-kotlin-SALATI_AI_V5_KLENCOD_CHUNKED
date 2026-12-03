# صلاتي — الذكاء الاصطناعي الإسلامي (SALATI AI V5)

الإصدار الخامس (**V5.0.0**) من مشروع **SALATI AI** لبناء وتدريب نموذج لغوي إسلامي عربي مستقل من الصفر — مع الحفاظ الكامل على جميع الإصدارات السابقة (`v1_0_backup/`, `v2_1_backup/`, `v4_0_backup/`) وبدون أي أوزان مسبقة أو استدعاء لأي LLM API خارجي.

## أبرز إنجازات V5 الحقيقية
1. **ترقية حقيقية مُثبتة على بيانات الاختبار المحجوبة (`v5.0.0` PROMOTED)**:
   - استئناف التدريب من `v2.1.0` مع **Token-Dropout Regularization (5%) + Cosine LR Decay + High Weight Decay (0.06)**.
   - انخفضت خسارة التحقق من **`4.0208` ← `3.8278`**.
   - انخفضت خسارة الاختبار المحجوبة من **`3.7147` ← `3.5416`**، وبذلك تمّت ترقية **`v5.0.0`** رسمياً في `model_registry.json` وتضمين `salati_ai_v5_int8.saim` داخل تطبيق أندرويد.
2. **تجربة معمارية مضبوطة (MQA vs GQA vs MHA)**:
   - قياس فعلي للذاكرة وزمن التوليد والخسارة بين `MQA-1KV` (`54KB KV`) و`GQA-2KV` (`108KB KV`) و`MHA-6KV` (`324KB KV`)، إضافة لإعدادات التوسّع حتى `3B` و`7B` (`docs/GPU_DEPLOYMENT.md`).
3. **نظام الاستحواذ والاسترجاع عبر الإنترنت والأمان (`ai_engine/online/`)**:
   - سجل مصادر موثّقة الروابط والتراخيص (`source_registry.json`: Tanzil CC BY 3.0، OpenITI، Arabic Wikipedia CC BY-SA 4.0).
   - موجّه استعلامات سداسي المسارات (`query_router.py`)، وطبقة حماية ضد حقن التعليمات (`prompt_injection_guard.py`)، وتخزين مؤقت (`DiskTtlCache`) مع استئناف تنزيل وفحص SHA-256 (`online_acquisition.py`).
4. **تطبيق أندرويد V5 (`app/`)**:
   - يعمل بنموذج **`salati_ai_v5_int8.saim`** محلياً مع **GQA + SWA + KV-Cache + INT4/INT8**، وإظهار شارات أصل المعلومة (`نموذج صلاتي المحلي` / `مرجع إسلامي محلي موثّق` / `مصدر عبر الإنترنت`)، ومؤشر الاتصال، وخيار الاسترجاع المرجعي الآمن عبر HTTPS مع بديل كامل دون إنترنت.

## الاستيراد في Klencod IDE
فك ضغط `SALATI_AI_V5_ULTIMATE.zip` واستورد مجلد `salati_ai` في Klencod IDE (`compileSdk = 34`, `Kotlin 2.0.21`, `AGP 8.6.1`). راجع `CONTINUE_DEVELOPMENT.md` و`docs/PROJECT_AUDIT.md` و`docs/GPU_DEPLOYMENT.md` لمواصلة التطوير على خوادم GPU.
