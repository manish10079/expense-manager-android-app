package com.mknlabs.expensetracker.data.constants

/**
 * Default multi-language Remote Config payloads for the in-app update dialog.
 * Live copy still comes from Firebase Remote Config; these strings are the
 * canonical map (and unit-test fixtures) for all app locales except `system`.
 */
object AppStringsPayload {
    val releaseNotesJson = """
      {
        "en": "What's New 300 (2.280.0)\n• New Notification History: see all your past alerts in one place.\n• Delete one notification or select all, with Undo.\n• In-app alerts for budgets, large transactions, goals, sync and backup.\n• New Archive screen for recurring rules.\n• Fixed \"All settled\" budget state and theme fonts.",
        "or": "ନୂଆ କଣ 300 (2.280.0)\n• ନୂଆ ନୋଟିଫିକେସନ୍ ଇତିହାସ: ଆପଣଙ୍କ ସବୁ ପୁରୁଣା ସୂଚନା ଏକ ସ୍ଥାନରେ ଦେଖନ୍ତୁ।\n• ଗୋଟିଏ ନୋଟିଫିକେସନ୍ ଡିଲିଟ୍ କରନ୍ତୁ କିମ୍ବା ସବୁ ବାଛି ଡିଲିଟ୍ କରନ୍ତୁ, ଅନଡୁ ସହିତ।\n• ବଜେଟ୍, ବଡ଼ ଲେନଦେନ, ଲକ୍ଷ୍ୟ, ସିଙ୍କ୍ ଓ ବ୍ୟାକଅପ୍ ପାଇଁ ଆପ୍ ଭିତରେ ସୂଚନା।\n• ପୁନରାବୃତ୍ତି ନିୟମ ପାଇଁ ନୂଆ ଆର୍କାଇଭ୍ ସ୍କ୍ରିନ୍।\n• ବଜେଟ୍‌ର \"All settled\" ସ୍ଥିତି ଓ ଥିମ୍ ଫଣ୍ଟ ଠିକ୍ କରାଗଲା।",
        "hi": "नया क्या है 300 (2.280.0)\n• नया नोटिफिकेशन इतिहास: अपने सभी पुराने अलर्ट एक जगह देखें।\n• एक नोटिफिकेशन हटाएं या सभी चुनकर हटाएं, अनडू के साथ।\n• बजट, बड़े लेनदेन, लक्ष्य, सिंक और बैकअप के लिए ऐप में अलर्ट।\n• आवर्ती नियमों के लिए नई आर्काइव स्क्रीन।\n• बजट की \"All settled\" स्थिति और थीम फ़ॉन्ट ठीक किए।",
        "kn": "ಹೊಸತೇನು 300 (2.280.0)\n• ಹೊಸ ನೋಟಿಫಿಕೇಶನ್ ಇತಿಹಾಸ: ನಿಮ್ಮ ಹಿಂದಿನ ಎಲ್ಲಾ ಎಚ್ಚರಿಕೆಗಳನ್ನು ಒಂದೇ ಕಡೆ ನೋಡಿ.\n• ಒಂದು ನೋಟಿಫಿಕೇಶನ್ ಅಳಿಸಿ ಅಥವಾ ಎಲ್ಲವನ್ನೂ ಆಯ್ಕೆಮಾಡಿ ಅಳಿಸಿ, ರದ್ದುಮಾಡುವುದರೊಂದಿಗೆ.\n• ಬಜೆಟ್, ದೊಡ್ಡ ವಹಿವಾಟು, ಗುರಿ, ಸಿಂಕ್ ಮತ್ತು ಬ್ಯಾಕಪ್‌ಗಾಗಿ ಆ್ಯಪ್‌ನಲ್ಲಿ ಎಚ್ಚರಿಕೆಗಳು.\n• ಪುನರಾವರ್ತಿತ ನಿಯಮಗಳಿಗೆ ಹೊಸ ಆರ್ಕೈವ್ ಸ್ಕ್ರೀನ್.\n• ಬಜೆಟ್‌ನ \"All settled\" ಸ್ಥಿತಿ ಮತ್ತು ಥೀಮ್ ಫಾಂಟ್‌ಗಳನ್ನು ಸರಿಪಡಿಸಲಾಗಿದೆ.",
        "ta": "புதியவை 300 (2.280.0)\n• புதிய அறிவிப்பு வரலாறு: முந்தைய அனைத்து எச்சரிக்கைகளையும் ஒரே இடத்தில் பார்க்கவும்.\n• ஒரு அறிவிப்பை நீக்கவும் அல்லது அனைத்தையும் தேர்ந்தெடுத்து நீக்கவும், செயல்தவிர்ப்புடன்.\n• பட்ஜெட், பெரிய பரிவர்த்தனைகள், இலக்குகள், ஒத்திசைவு மற்றும் காப்புப்பிரதிக்கான ஆப்ஸ் எச்சரிக்கைகள்.\n• தொடர் விதிகளுக்கான புதிய காப்பகத் திரை.\n• பட்ஜெட்டின் \"All settled\" நிலை மற்றும் தீம் எழுத்துருக்கள் சரிசெய்யப்பட்டன.",
        "bn": "নতুন কী 300 (2.280.0)\n• নতুন নোটিফিকেশন ইতিহাস: আপনার সব পুরনো সতর্কতা এক জায়গায় দেখুন।\n• একটি নোটিফিকেশন মুছুন বা সব নির্বাচন করে মুছুন, আনডু সহ।\n• বাজেট, বড় লেনদেন, লক্ষ্য, সিঙ্ক ও ব্যাকআপের জন্য অ্যাপের ভেতরে সতর্কতা।\n• রিকারিং নিয়মের জন্য নতুন আর্কাইভ স্ক্রিন।\n• বাজেটের \"All settled\" অবস্থা ও থিম ফন্ট ঠিক করা হয়েছে।",
        "mr": "नवीन काय 300 (2.280.0)\n• नवीन नोटिफिकेशन इतिहास: तुमचे सर्व जुने अलर्ट एकाच ठिकाणी पहा.\n• एक नोटिफिकेशन हटवा किंवा सर्व निवडून हटवा, अनडूसह.\n• बजेट, मोठे व्यवहार, ध्येये, सिंक आणि बॅकअपसाठी अॅपमधील अलर्ट.\n• आवर्ती नियमांसाठी नवीन आर्काइव्ह स्क्रीन.\n• बजेटची \"All settled\" स्थिती आणि थीम फॉन्ट दुरुस्त केले.",
        "ml": "പുതിയത് എന്തെല്ലാം 300 (2.280.0)\n• പുതിയ നോട്ടിഫിക്കേഷൻ ചരിത്രം: മുൻകാല മുന്നറിയിപ്പുകൾ എല്ലാം ഒരിടത്ത് കാണുക.\n• ഒരു നോട്ടിഫിക്കേഷൻ ഇല്ലാതാക്കുക അല്ലെങ്കിൽ എല്ലാം തിരഞ്ഞെടുത്ത് ഇല്ലാതാക്കുക, പഴയപടിയാക്കൽ സഹിതം.\n• ബജറ്റ്, വലിയ ഇടപാടുകൾ, ലക്ഷ്യങ്ങൾ, സിങ്ക്, ബാക്കപ്പ് എന്നിവയ്ക്കുള്ള ആപ്പിലെ മുന്നറിയിപ്പുകൾ.\n• ആവർത്തിക്കുന്ന നിയമങ്ങൾക്കായി പുതിയ ആർക്കൈവ് സ്ക്രീൻ.\n• ബജറ്റിലെ \"All settled\" നിലയും തീം ഫോണ്ടുകളും ശരിയാക്കി.",
        "te": "కొత్తది ఏమిటి 300 (2.280.0)\n• కొత్త నోటిఫికేషన్ చరిత్ర: మీ పాత హెచ్చరికలన్నింటినీ ఒకే చోట చూడండి.\n• ఒక నోటిఫికేషన్ తొలగించండి లేదా అన్నీ ఎంచుకుని తొలగించండి, రద్దుతో.\n• బడ్జెట్‌లు, పెద్ద లావాదేవీలు, లక్ష్యాలు, సింక్ మరియు బ్యాకప్ కోసం యాప్‌లో హెచ్చరికలు.\n• పునరావృత నియమాల కోసం కొత్త ఆర్కైవ్ స్క్రీన్.\n• బడ్జెట్ \"All settled\" స్థితి మరియు థీమ్ ఫాంట్‌లు సరిచేయబడ్డాయి.",
        "pa": "ਨਵਾਂ ਕੀ ਹੈ 300 (2.280.0)\n• ਨਵਾਂ ਨੋਟੀਫਿਕੇਸ਼ਨ ਇਤਿਹਾਸ: ਆਪਣੇ ਸਾਰੇ ਪੁਰਾਣੇ ਅਲਰਟ ਇੱਕ ਥਾਂ 'ਤੇ ਵੇਖੋ।\n• ਇੱਕ ਨੋਟੀਫਿਕੇਸ਼ਨ ਮਿਟਾਓ ਜਾਂ ਸਾਰੇ ਚੁਣ ਕੇ ਮਿਟਾਓ, ਅਨਡੂ ਨਾਲ।\n• ਬਜਟ, ਵੱਡੇ ਲੈਣ-ਦੇਣ, ਟੀਚਿਆਂ, ਸਿੰਕ ਅਤੇ ਬੈਕਅੱਪ ਲਈ ਐਪ ਵਿੱਚ ਅਲਰਟ।\n• ਦੁਹਰਾਉਣ ਵਾਲੇ ਨਿਯਮਾਂ ਲਈ ਨਵੀਂ ਆਰਕਾਈਵ ਸਕ੍ਰੀਨ।\n• ਬਜਟ ਦੀ \"All settled\" ਸਥਿਤੀ ਅਤੇ ਥੀਮ ਫੌਂਟ ਠੀਕ ਕੀਤੇ।",
        "gu": "નવું શું છે 300 (2.280.0)\n• નવો નોટિફિકેશન ઇતિહાસ: તમારા બધા જૂના સૂચનો એક જ જગ્યાએ જુઓ.\n• એક નોટિફિકેશન કાઢી નાખો અથવા બધા પસંદ કરીને કાઢી નાખો, અનડૂ સાથે.\n• બજેટ, મોટા વ્યવહારો, લક્ષ્યો, સિંક અને બેકઅપ માટે એપમાં સૂચનો.\n• પુનરાવર્તિત નિયમો માટે નવી આર્કાઇવ સ્ક્રીન.\n• બજેટની \"All settled\" સ્થિતિ અને થીમ ફોન્ટ સુધાર્યા.",
        "as": "নতুন কি 300 (2.280.0)\n• নতুন জাননী ইতিহাস: আপোনাৰ সকলো পুৰণি সতৰ্কবাণী এঠাইত চাওক।\n• এটা জাননী মচক বা সকলো বাছি মচক, আনডুৰ সৈতে।\n• বাজেট, ডাঙৰ লেনদেন, লক্ষ্য, চিংক আৰু বেকআপৰ বাবে এপৰ ভিতৰত সতৰ্কবাণী।\n• পুনৰাবৃত্তি নিয়মৰ বাবে নতুন আৰ্কাইভ স্ক্ৰীন।\n• বাজেটৰ \"All settled\" অৱস্থা আৰু থীম ফণ্ট শুধৰোৱা হ'ল।",
        "es": "Novedades 300 (2.280.0)\n• Nuevo historial de notificaciones: consulta todos tus avisos anteriores en un solo lugar.\n• Borra una notificación o selecciónalas todas, con Deshacer.\n• Avisos dentro de la app para presupuestos, transacciones grandes, metas, sincronización y copias de seguridad.\n• Nueva pantalla Archivo para reglas recurrentes.\n• Corregidos el estado \"Todo al día\" del presupuesto y las fuentes del tema.",
        "pt-BR": "Novidades 300 (2.280.0)\n• Novo histórico de notificações: veja todos os avisos anteriores em um só lugar.\n• Exclua uma notificação ou selecione todas, com Desfazer.\n• Avisos no app para orçamentos, transações grandes, metas, sincronização e backup.\n• Nova tela Arquivo para regras recorrentes.\n• Corrigidos o estado \"Tudo quitado\" do orçamento e as fontes do tema.",
        "fr": "Nouveautés 300 (2.280.0)\n• Nouvel historique des notifications : consultez tous vos anciens avis au même endroit.\n• Supprimez une notification ou sélectionnez-les toutes, avec Annuler.\n• Alertes dans l'application pour les budgets, les transactions importantes, les objectifs, la synchronisation et la sauvegarde.\n• Nouvel écran Archive pour les règles récurrentes.\n• Correction de l'état « Tout est réglé » du budget et des polices du thème.",
        "de": "Neuigkeiten 300 (2.280.0)\n• Neuer Benachrichtigungsverlauf: Alle früheren Hinweise an einem Ort.\n• Eine Benachrichtigung oder alle auswählen und löschen, mit Rückgängig.\n• Hinweise in der App für Budgets, große Buchungen, Ziele, Sync und Backup.\n• Neuer Archiv-Bildschirm für wiederkehrende Regeln.\n• Budget-Status „Alles beglichen“ und Theme-Schriften korrigiert.",
        "id": "Yang baru 300 (2.280.0)\n• Riwayat Notifikasi baru: lihat semua peringatan lama di satu tempat.\n• Hapus satu notifikasi atau pilih semua, dengan Urungkan.\n• Peringatan dalam aplikasi untuk anggaran, transaksi besar, target, sinkronisasi, dan cadangan.\n• Layar Arsip baru untuk aturan berulang.\n• Status \"Semua lunas\" anggaran dan font tema diperbaiki.",
        "ja": "新着情報 300 (2.280.0)\n• 新しい通知履歴：過去の通知をすべて1か所で確認できます。\n• 通知を1件削除、またはすべて選択して削除。元に戻すこともできます。\n• 予算、大きな取引、目標、同期、バックアップのアプリ内通知。\n• 定期ルール用の新しいアーカイブ画面。\n• 予算の「すべて精算済み」状態とテーマのフォントを修正。",
        "ko": "새로운 기능 300 (2.280.0)\n• 새 알림 기록: 지난 알림을 한곳에서 모두 확인하세요.\n• 알림 하나를 삭제하거나 전체 선택해 삭제하고, 실행 취소할 수 있습니다.\n• 예산, 큰 거래, 목표, 동기화, 백업을 위한 앱 내 알림.\n• 반복 규칙을 위한 새 보관 화면.\n• 예산의 \"모두 정산됨\" 상태와 테마 글꼴을 수정했습니다.",
        "it": "Novità 300 (2.280.0)\n• Nuovo storico notifiche: vedi tutti gli avvisi passati in un unico posto.\n• Elimina una notifica o selezionale tutte, con Annulla.\n• Avvisi nell'app per budget, transazioni grandi, obiettivi, sincronizzazione e backup.\n• Nuova schermata Archivio per le regole ricorrenti.\n• Corretti lo stato \"Tutto saldato\" del budget e i font del tema.",
        "ru": "Что нового 300 (2.280.0)\n• Новый журнал уведомлений: все прошлые оповещения в одном месте.\n• Удалите одно уведомление или выберите все, с отменой действия.\n• Оповещения в приложении о бюджетах, крупных операциях, целях, синхронизации и резервном копировании.\n• Новый экран «Архив» для повторяющихся правил.\n• Исправлены статус бюджета «Всё оплачено» и шрифты темы."
      }
    """.trimIndent()

    val titlesJson = """
      {
        "en": "What's new",
        "or": "ନୂଆ କଣ",
        "hi": "नया क्या है",
        "kn": "ಹೊಸತೇನು",
        "ta": "புதியவை",
        "bn": "নতুন কী",
        "mr": "नवीन काय",
        "ml": "പുതിയത് എന്തെല്ലാം",
        "te": "కొత్తది ఏమిటి",
        "pa": "ਨਵਾਂ ਕੀ ਹੈ",
        "gu": "નવું શું છે",
        "as": "নতুন কি",
        "es": "Novedades",
        "pt-BR": "Novidades",
        "fr": "Nouveautés",
        "de": "Neuigkeiten",
        "id": "Yang baru",
        "ja": "新着情報",
        "ko": "새로운 기능",
        "it": "Novità",
        "ru": "Что нового"
      }
    """.trimIndent()
}
