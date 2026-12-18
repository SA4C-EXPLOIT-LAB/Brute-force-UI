# BruteForge Android

ffuf, hydra, gobuster, feroxbuster, dirsearch, wfuzz, medusa — এক অ্যাপে, গ্রাফিক্যাল।

## বিল্ড

GitHub-এ পুশ করলেই Actions `BruteForge-<n>.apk` আর্টিফ্যাক্ট বানাবে (Actions → রান → Artifact)।
লোকালি: `gradle :app:assembleDebug`।

## প্রথম চালু

1. টুল ট্যাবে গিয়ে দরকারি টুল ডাউনলোড করুন।
2. hydra/medusa/dirsearch/wfuzz এর জন্য **রানটাইম ইনস্টল** চাপুন।
3. স্ক্যান ট্যাবে লিংক পেস্ট করুন — বাকিটা অটো।

## নোট

- ইভেশন ডিফল্টে চালু (ডিলে, জিটার, UA রোটেশন, XFF, রেট ক্যাপ)।
- রিপোর্ট HTML/PDF/MD/JSON/CSV/TXT — এক ট্যাপে শেয়ার বা ফোল্ডারে সেভ।
- সব ডেটা অ্যাপের নিজের ফোল্ডারে, ইন্টারনেট ছাড়াও ডিকশনারি লেখা যায়।
