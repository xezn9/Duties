# Duties push Worker (مجاني)

1. Firebase Console > Project settings > Service accounts > Generate new private key (ينزل ملف JSON).
2. Cloudflare (dash.cloudflare.com) > Workers & Pages > Create > Hello World > Deploy > Edit code:
   امسح كل شي والصق محتوى `worker.js` > Deploy.
3. Worker > Settings > Variables and Secrets:
   - FIREBASE_PROJECT_ID = duties-a11bf        (Text)
   - DB_URL = https://duties-a11bf-default-rtdb.firebaseio.com   (Text — انسخه من تبويب Realtime Database)
   - SERVICE_ACCOUNT = محتوى ملف الـ JSON كله   (Secret)
4. انسخ رابط الـ Worker وحطه بـ `PushConfig.WORKER_URL` داخل `app/src/main/java/com/duties/Push.kt`.
5. انشر `database.rules.json` الجديد بـ Firebase (Realtime Database > Rules) — لازم تنشره من جديد حتى تشتغل طلبات الانضمام للقنوات الخاصة (عقدة `requests`).

---

## البلاغات (الإبلاغ عن القناة) — تحديث جديد

الـ Worker صار يستقبل `POST /report` ويقرر هل القناة مخالفة، وإذا ثبتت المخالفة يكتب `chats/{id}/block` (حظر الرسائل 3 أيام).

1. الصق `worker.js` الجديد بدل القديم في Cloudflare > Deploy.
2. (مهم للتحقق القوي) Worker > Settings > Variables and Secrets:
   - `ANTHROPIC_API_KEY` = مفتاح Anthropic API (Secret). بدونه يشتغل فاحص كلمات ضعيف يمسك الشتائم والتهديدات الواضحة فقط ولا يشوف الصور.
   - `MOD_MODEL` (اختياري، Text) = اسم الموديل. الافتراضي `claude-haiku-5-5`.
3. انشر `database.rules.json` الجديد بـ Firebase (Realtime Database > Rules).
4. خدمة الحساب (Service account) نفسها تكفي: الـ Worker صار يقرأ اسم القناة وبايوها وصورتها من Firestore.

اللي يتسجل للمراجعة: `moderation/channels/{id}/strikes` (سبب الحظر، الثقة، الرسائل الدليل) و`moderation/reporters/{uid}` (عدد بلاغات الشخص المرفوضة).
