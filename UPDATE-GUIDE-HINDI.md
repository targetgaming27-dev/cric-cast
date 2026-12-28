# CRIC CAST — ऐप के अंदर अपडेट: होस्टिंग गाइड (मुफ़्त, GitHub)

ऐप के अंदर अपडेट ऐसे काम करता है: ऐप इंटरनेट पर रखी एक छोटी फ़ाइल
**version.json** पढ़ता है। उसमें नया वर्शन (versionCode बड़ा) मिला तो
"नया अपडेट उपलब्ध है" दिखता है, UPDATE दबाने पर APK डाउनलोड होकर
Install पूछता है।

इसके लिए दो फ़ाइलें इंटरनेट पर पक्की जगह रखनी हैं:

1. `version.json` — कौन-सा वर्शन सबसे नया है + APK का लिंक
2. `CricCast.apk` — नया ऐप

GitHub पर दोनों मुफ़्त रख सकते हैं। एक बार सेटअप, फिर हर अपडेट आसान।

---

## एक बार का सेटअप (Askar को करना है)

### 1. GitHub अकाउंट बनाओ
- https://github.com खोलो → **Sign up**
- अपनी Gmail से अकाउंट बनाओ (पासवर्ड किसी को मत दो, Muse को भी नहीं)

### 2. Repo बनाओ
- लॉगिन के बाद ऊपर दाएँ **+** → **New repository**
- Repository name: `cric-cast`
- **Public** चुनो (Private होगा तो ऐप फ़ाइल नहीं पढ़ पाएगा)
- **Create repository** दबाओ

### 3. version.json अपलोड करो
- Repo में **Add file → Upload files**
- Muse की दी हुई `version.json` फ़ाइल अपलोड करो → **Commit changes**
- फ़ाइल का पक्का लिंक (raw URL) ऐसा होगा:

  `https://raw.githubusercontent.com/<तुम्हारा-username>/cric-cast/main/version.json`

  (username वही जो GitHub अकाउंट बनाते समय रखा था)

### 4. APK अपलोड करो (Release बनाकर)
- Repo में दाएँ तरफ **Releases → Create a new release**
- Tag: `v1.2` लिखो → **Publish** से पहले नीचे **Attach binaries** में
  `CricCast.apk` फ़ाइल डालो
- **Publish release** दबाओ
- APK का लिंक ऐसा होगा:

  `https://github.com/<username>/cric-cast/releases/download/v1.2/CricCast.apk`

### 5. version.json में सही लिंक डालो
- Repo में `version.json` खोलो → पेंसिल (Edit) आइकन
- `apkUrl` में ऊपर वाला असली APK लिंक डालो
  (अगर username `askar` नहीं है तो वहाँ अपना username लिखो)
- **Commit changes**

### 6. ऐप में URL सेट करो (एक बार)
- CRIC CAST ऐप खोलो → नीचे **4 • App Update** हिस्सा
- **Update URL** ख़ाने में raw वाला लिंक पेस्ट करो:
  `https://raw.githubusercontent.com/<username>/cric-cast/main/version.json`
- **UPDATE URL SAVE KARO** दबाओ — ऐप तुरंत चेक करके बताएगा

> नोट: ऐप में पहले से placeholder URL
> `https://raw.githubusercontent.com/targetgaming27-dev/cric-cast/main/version.json`
> डाला है। अगर तुम्हारा GitHub username सच में `askar` है और repo का नाम
> `cric-cast` है, तो कुछ सेट करने की ज़रूरत ही नहीं — अपडेट अपने-आप चलेगा।

---

## हर नए अपडेट पर (Muse करेगा + Askar अपलोड करेगा)

1. Muse नया APK बनाता है — versionCode हर बार 1 बढ़ता है
   (v1.2 = 3, v1.3 = 4, …) और वही signing key रहती है, इसलिए नया ऐप
   पुराने के ऊपर इंस्टॉल होता है, सेटिंग नहीं उड़ती।
2. GitHub पर नई Release बनाओ (tag `v1.3` आदि) और नया `CricCast.apk`
   attach करके Publish करो।
3. `version.json` edit करो: नया `versionCode`, `versionName`,
   नया `apkUrl` और `notes` में क्या नया है।
4. बस। जिनके फ़ोन में ऐप है, उन्हें ऐप खोलने पर (ज़्यादा से ज़्यादा
   6 घंटे के अंदर) "नया अपडेट उपलब्ध है" दिखेगा। तुरंत देखना हो तो
   ऐप में **CHECK UPDATE / अपडेट चेक करो** दबाएँ।

## ध्यान देने वाली बातें

- **version.json सबसे आख़िर में बदलो** — पहले APK Release publish करो,
  फिर version.json अपडेट करो, वरना ऐप ऐसा APK डाउनलोड करने जाएगा
  जो अभी है ही नहीं।
- Repo **Public** रखो, वरना ऐप version.json नहीं पढ़ पाएगा।
- APK का नाम हर Release में `CricCast.apk` ही रखो तो लिंक का पैटर्न
  आसान रहता है।
- पहली बार अपडेट इंस्टॉल करते समय फ़ोन "Install unknown apps"
  की अनुमति माँग सकता है — ऐप खुद सेटिंग तक ले जाएगा, वहाँ
  CRIC CAST के लिए अनुमति ON कर दो। उसके बाद हर अपडेट सीधा लगेगा।
- Signing key (keystore) कभी मत खोना — वही key न हो तो अपडेट
  पुराने ऐप के ऊपर नहीं लगेगा।
