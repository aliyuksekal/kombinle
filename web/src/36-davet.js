/* ---------- Arkadaşını getir, Kraliçe Modu kazan ----------
   Her hesabın kişisel davet linki vardır: Google Play adresine "referrer=davet=KOD" eklenir.
   Arkadaş uygulamayı bu linkten yükleyip kayıt olunca 3 gün Kraliçe Modu kazanır.
   Davet eden için arkadaş, 7 farklı günde uygulamayı gerçekten kullanınca sayılır;
   her 100 sayılan arkadaş 1 ay, 1000 sayılan arkadaş ömür boyu Kraliçe Modu verir.
   Sayma ve ödül sunucudadır; telefon yalnız kodu okur ve gösterir. */

function davetLinki(kod) {
  return PLAY_ADRES + '&referrer=' + encodeURIComponent('davet=' + kod);
}
/* Play'den gelen kod (Kombinle uygulamasında); yoksa boş */
function davetKoduYerel() {
  try { if (YEREL && typeof YEREL.davetKodu === 'function') { var k = String(YEREL.davetKodu() || ''); return /^[a-f0-9]{12}$/.test(k) ? k : ''; } } catch (e) { }
  return '';
}
function davetKoduTemizle(v) {
  var k = String(v || '').toLowerCase().replace(/[^a-f0-9]/g, '').slice(0, 12);
  return k.length === 12 ? k : '';
}
function davetPaylas(kod) {
  olay('davet'); LS.yaz('davetEtti', true);
  metinPaylas(t('agMesaj', davetLinki(kod)), 'whatsapp');
}
function arkadasGetirSayfasi() {
  var hb = hesapBilgi();
  if (!hb) { tost(t('agGirisGerek')); if (typeof girisIste === 'function') girisIste(); return; }
  var gov = h('div', { class: 'ag-sayfa' }, h('div', { class: 'g-yukleniyor' }, h('span', { class: 'yukleniyor' })));
  sayfaAc({ baslik: t('agBaslik'), icerik: gov });
  yzIste('/v1/davetim', {}, 20000).then(function (v) {
    temizle(gov);
    var kod = /^[a-f0-9]{12}$/.test(v.kod || '') ? v.kod : '';
    var sayilan = Math.max(0, v.sayilan | 0), bekleyen = Math.max(0, v.bekleyen | 0);
    var blok = v.blok | 0 || 100, omurHedef = v.omurHedef | 0 || 1000;
    var buBlok = v.omur ? blok : sayilan % blok, oran = v.omur ? 100 : Math.round(100 * buBlok / blok);
    gov.appendChild(h('div', { class: 'ag-kahraman' },
      h('div', { class: 'ag-tac' }, ikon('tac')),
      h('h3', { text: t('agKahraman') }),
      h('p', { class: 'ayar-not', text: t('agAciklama', blok, omurHedef, v.hediyeGun | 0 || 3) })));
    /* ilerleme */
    gov.appendChild(h('div', { class: 'ag-kart' },
      h('div', { class: 'ag-sayi' }, h('b', { text: String(v.omur ? omurHedef : buBlok) }), h('span', { text: ' / ' + blok })),
      h('div', { class: 'ag-cubuk' }, h('i', { style: { width: oran + '%' } })),
      h('p', { class: 'ag-alt', text: v.omur ? t('agOmurVar') : t('agSonraki', blok - buBlok) }),
      h('div', { class: 'ag-satirlar' },
        h('div', null, h('span', { text: t('agSayilan') }), h('b', { text: String(sayilan) })),
        h('div', null, h('span', { text: t('agBekleyen') }), h('b', { text: String(bekleyen) })),
        h('div', null, h('span', { text: t('agKazanilan') }), h('b', { text: v.omur ? t('agOmurBoyu') : t('agAy', v.odulAy | 0) })),
        h('div', null, h('span', { text: t('agOmurHedef') }), h('b', { text: Math.min(sayilan, omurHedef) + ' / ' + omurHedef })))));
    /* link */
    if (kod) {
      var link = davetLinki(kod);
      gov.appendChild(h('div', { class: 'ag-kart' },
        h('p', { class: 'ag-etiket', text: t('agLinkin') }),
        h('div', { class: 'ag-link', text: link }),
        h('div', { class: 'ag-dugmeler' },
          h('button', { class: 'btn ana', on: { click: function () { davetPaylas(kod); } } }, ikon('paylas', 'k'), t('agPaylas')),
          h('button', { class: 'btn ikincil', on: { click: function () {
            try { navigator.clipboard.writeText(link).then(function () { tost(t('agKopyalandi')); }, function () { tost(link); }); } catch (e) { tost(link); }
          } } }, t('agKopyala'))),
        h('p', { class: 'ayar-not', text: t('agKodun', kod) })));
    }
    /* kurallar */
    gov.appendChild(h('div', { class: 'ag-kart' },
      h('p', { class: 'ag-etiket', text: t('agKurallar') }),
      h('ul', { class: 'ag-kural' },
        h('li', { text: t('agK1', v.gun | 0 || 7) }), h('li', { text: t('agK2') }), h('li', { text: t('agK3') }), h('li', { text: t('agK4') }))));
  }).catch(function (x) {
    temizle(gov);
    gov.appendChild(h('p', { class: 'ayar-not', style: { 'text-align': 'center' }, text: yzHataMetni(x, t('agHata')) }));
  });
}

Object.assign(DIL.tr, {
  agBaslik: 'Arkadaşını getir', agSatir: 'Arkadaşını getir, Kraliçe Modu kazan', agSatirAlt: 'Linkini paylaş; arkadaşına 3 gün hediye',
  agKahraman: 'Arkadaşını getir, Kraliçe Modu kazan 👑',
  agAciklama: function (b, o, g) { return 'Davet linkini paylaş. Linkten yükleyip kayıt olan arkadaşın ' + g + ' gün Kraliçe Modu kazanır. Uygulamayı gerçekten kullanan her ' + b + ' arkadaşın için 1 ay, ' + o + ' arkadaşa ulaşınca ömür boyu Kraliçe Modu senin!'; },
  agSonraki: function (n) { return 'Bir sonraki 1 ay Kraliçe Modu için ' + n + ' arkadaş kaldı'; },
  agOmurVar: 'Ömür boyu Kraliçe Modu senin 👑', agSayilan: 'Sayılan arkadaş', agBekleyen: 'Bekleyen (henüz 7 gün olmadı)', agKazanilan: 'Kazandığın',
  agAy: function (n) { return n + ' ay'; }, agOmurBoyu: 'Ömür boyu', agOmurHedef: 'Ömür boyu hedefi',
  agLinkin: 'Senin davet linkin', agPaylas: 'Linki paylaş', agKopyala: 'Kopyala', agKopyalandi: 'Davet linkin kopyalandı',
  agKodun: function (k) { return 'Davet kodun: ' + k + ' (arkadaşın kayıt olurken elle de yazabilir)'; },
  agKurallar: 'Nasıl sayılır?',
  agK1: function (g) { return 'Arkadaşın kayıt olduktan sonra ' + g + ' farklı günde uygulamayı açıp kombin, sohbet, paylaşım gibi özellikleri kullanınca sayılır.'; },
  agK2: 'Her telefon yalnız bir kez davetli olabilir; aynı telefonda ikinci hesap açılamaz.',
  agK3: 'Kendini davet edemezsin; davet kodu yalnız kayıt olurken eklenir.',
  agK4: 'Kraliçe Modu süresi mevcut sürenin üstüne eklenir.',
  agGirisGerek: 'Davet linkin için önce giriş yap ya da hesap aç.', agHata: 'Davet bilgisi şu an alınamadı. Biraz sonra tekrar dene.',
  agMesaj: function (u) { return "Kombinle'yi denedin mi? Dolabındaki kıyafetlerle her sabah hava durumuna göre kombin öneriyor 👗✨ Bu linkten yüklersen 3 gün Kraliçe Modu hediye: " + u; },
  agDavetKodu: 'Davet kodu (isteğe bağlı)', agHediyeGeldi: 'Hoş geldin! Davet hediyen: 3 gün Kraliçe Modu 👑'
});
Object.assign(DIL.en, {
  agBaslik: 'Invite friends', agSatir: 'Invite friends, earn Queen Mode', agSatirAlt: 'Share your link; your friend gets 3 days free',
  agKahraman: 'Invite friends, earn Queen Mode 👑',
  agAciklama: function (b, o, g) { return 'Share your invite link. Friends who install from it and sign up get ' + g + ' days of Queen Mode. For every ' + b + ' friends who really use the app you get 1 month, and at ' + o + ' friends Queen Mode is yours for life!'; },
  agSonraki: function (n) { return n + ' more friends for your next month of Queen Mode'; },
  agOmurVar: 'Queen Mode is yours for life 👑', agSayilan: 'Counted friends', agBekleyen: 'Pending (not 7 days yet)', agKazanilan: 'You earned',
  agAy: function (n) { return n + (n === 1 ? ' month' : ' months'); }, agOmurBoyu: 'Lifetime', agOmurHedef: 'Lifetime goal',
  agLinkin: 'Your invite link', agPaylas: 'Share link', agKopyala: 'Copy', agKopyalandi: 'Invite link copied',
  agKodun: function (k) { return 'Your invite code: ' + k + ' (friends can also type it when signing up)'; },
  agKurallar: 'How is it counted?',
  agK1: function (g) { return 'A friend counts after signing up and using the app on ' + g + ' different days (outfits, chat, sharing and more).'; },
  agK2: 'Each phone can be invited only once; a phone can have only one account.',
  agK3: "You can't invite yourself; the code can only be added when signing up.",
  agK4: 'Queen Mode time is added on top of the time you already have.',
  agGirisGerek: 'Sign in or create an account to get your invite link.', agHata: "Couldn't load your invite info. Please try again later.",
  agMesaj: function (u) { return 'Have you tried Kombinle? It suggests outfits from your own wardrobe every morning based on the weather 👗✨ Install from this link and get 3 days of Queen Mode free: ' + u; },
  agDavetKodu: 'Invite code (optional)', agHediyeGeldi: 'Welcome! Your invite gift: 3 days of Queen Mode 👑'
});
Object.assign(DIL.ru, {
  agBaslik: 'Пригласи подруг', agSatir: 'Пригласи подруг — получи Kombinle PRO', agSatirAlt: 'Поделись ссылкой; подруге 3 дня в подарок',
  agKahraman: 'Пригласи подруг — получи Kombinle PRO 👑',
  agAciklama: function (b, o, g) { return 'Поделись своей ссылкой. Подруга, которая установит приложение по ней и зарегистрируется, получит ' + g + ' дня Kombinle PRO. За каждые ' + b + ' подруг, которые действительно пользуются приложением, — 1 месяц, а за ' + o + ' подруг — Kombinle PRO навсегда!'; },
  agSonraki: function (n) { return 'До следующего месяца Kombinle PRO осталось подруг: ' + n; },
  agOmurVar: 'Kombinle PRO твой навсегда 👑', agSayilan: 'Засчитано', agBekleyen: 'Ожидают (ещё не 7 дней)', agKazanilan: 'Ты получила',
  agAy: function (n) { return n + ' мес.'; }, agOmurBoyu: 'Навсегда', agOmurHedef: 'Цель «навсегда»',
  agLinkin: 'Твоя ссылка-приглашение', agPaylas: 'Поделиться', agKopyala: 'Копировать', agKopyalandi: 'Ссылка скопирована',
  agKodun: function (k) { return 'Твой код: ' + k + ' (подруга может ввести его при регистрации)'; },
  agKurallar: 'Как засчитывается?',
  agK1: function (g) { return 'Подруга засчитывается, когда после регистрации пользуется приложением ' + g + ' разных дней (образы, чат, публикации).'; },
  agK2: 'Каждый телефон можно пригласить только один раз; на одном телефоне — один аккаунт.',
  agK3: 'Нельзя пригласить себя; код добавляется только при регистрации.',
  agK4: 'Время Kombinle PRO добавляется к текущему.',
  agGirisGerek: 'Войди или создай аккаунт, чтобы получить ссылку.', agHata: 'Не удалось загрузить данные. Попробуй позже.',
  agMesaj: function (u) { return 'Пробовала Kombinle? Каждое утро подбирает образ из твоего гардероба по погоде 👗✨ Установи по ссылке и получи 3 дня Kombinle PRO: ' + u; },
  agDavetKodu: 'Код приглашения (необязательно)', agHediyeGeldi: 'Добро пожаловать! Подарок: 3 дня Kombinle PRO 👑'
});
Object.assign(DIL.uz, {
  agBaslik: "Do'stingni chaqir", agSatir: "Do'stingni chaqir, Kombinle PRO yut", agSatirAlt: "Havolangni ulash; do'stingga 3 kun sovg'a",
  agKahraman: "Do'stingni chaqir, Kombinle PRO yut 👑",
  agAciklama: function (b, o, g) { return "Taklif havolangni ulash. Havola orqali o'rnatib ro'yxatdan o'tgan do'sting " + g + " kun Kombinle PRO oladi. Ilovadan haqiqatan foydalanadigan har " + b + " do'sting uchun 1 oy, " + o + " do'stga yetganda esa umrbod Kombinle PRO seniki!"; },
  agSonraki: function (n) { return "Keyingi 1 oy uchun yana " + n + " do'st kerak"; },
  agOmurVar: 'Kombinle PRO umrbod seniki 👑', agSayilan: "Hisoblangan do'stlar", agBekleyen: "Kutilmoqda (hali 7 kun bo'lmadi)", agKazanilan: 'Yutganing',
  agAy: function (n) { return n + ' oy'; }, agOmurBoyu: 'Umrbod', agOmurHedef: 'Umrbod maqsadi',
  agLinkin: 'Taklif havolang', agPaylas: 'Ulashish', agKopyala: 'Nusxalash', agKopyalandi: 'Havola nusxalandi',
  agKodun: function (k) { return "Taklif kodingiz: " + k + " (do'sting ro'yxatdan o'tishda yozishi ham mumkin)"; },
  agKurallar: 'Qanday hisoblanadi?',
  agK1: function (g) { return "Do'sting ro'yxatdan o'tgach ilovadan " + g + " xil kunda foydalansa (obraz, suhbat, ulashish) hisoblanadi."; },
  agK2: "Har bir telefon faqat bir marta taklif qilinadi; bitta telefonda bitta hisob.",
  agK3: "O'zingni taklif qila olmaysan; kod faqat ro'yxatdan o'tishda qo'shiladi.",
  agK4: "Kombinle PRO muddati mavjud muddatga qo'shiladi.",
  agGirisGerek: "Havola olish uchun kir yoki hisob och.", agHata: "Ma'lumot olinmadi. Birozdan so'ng qayta urin.",
  agMesaj: function (u) { return "Kombinle'ni sinab ko'rdingmi? Har tong ob-havoga qarab o'z kiyimlaringdan obraz tanlaydi 👗✨ Shu havoladan o'rnatsang 3 kun Kombinle PRO sovg'a: " + u; },
  agDavetKodu: 'Taklif kodi (ixtiyoriy)', agHediyeGeldi: "Xush kelibsan! Sovg'ang: 3 kun Kombinle PRO 👑"
});
Object.assign(DIL.ko, {
  agBaslik: '친구 초대', agSatir: '친구 초대하고 퀸 모드 받기', agSatirAlt: '링크를 공유하면 친구도 3일 무료',
  agKahraman: '친구 초대하고 퀸 모드 받기 👑',
  agAciklama: function (b, o, g) { return '초대 링크를 공유하세요. 링크로 설치하고 가입한 친구는 퀸 모드 ' + g + '일을 받아요. 앱을 실제로 사용하는 친구 ' + b + '명마다 1개월, ' + o + '명이 되면 퀸 모드 평생 이용!'; },
  agSonraki: function (n) { return '다음 1개월 퀸 모드까지 친구 ' + n + '명 남았어요'; },
  agOmurVar: '퀸 모드 평생 이용 중 👑', agSayilan: '인정된 친구', agBekleyen: '대기 중 (아직 7일 미만)', agKazanilan: '받은 혜택',
  agAy: function (n) { return n + '개월'; }, agOmurBoyu: '평생', agOmurHedef: '평생 목표',
  agLinkin: '내 초대 링크', agPaylas: '링크 공유', agKopyala: '복사', agKopyalandi: '초대 링크를 복사했어요',
  agKodun: function (k) { return '초대 코드: ' + k + ' (친구가 가입할 때 직접 입력해도 돼요)'; },
  agKurallar: '어떻게 인정되나요?',
  agK1: function (g) { return '친구가 가입 후 서로 다른 ' + g + '일 동안 앱을 사용하면(코디, 채팅, 공유 등) 인정돼요.'; },
  agK2: '휴대폰 한 대는 한 번만 초대될 수 있고, 한 대에 계정은 하나예요.',
  agK3: '자기 자신은 초대할 수 없고, 코드는 가입할 때만 입력할 수 있어요.',
  agK4: '퀸 모드 기간은 남은 기간에 더해져요.',
  agGirisGerek: '초대 링크를 받으려면 로그인하거나 계정을 만드세요.', agHata: '초대 정보를 불러오지 못했어요. 잠시 후 다시 시도하세요.',
  agMesaj: function (u) { return 'Kombinle 써 봤어? 매일 아침 날씨에 맞춰 내 옷장 옷으로 코디를 추천해 줘 👗✨ 이 링크로 설치하면 퀸 모드 3일 무료: ' + u; },
  agDavetKodu: '초대 코드 (선택)', agHediyeGeldi: '환영해요! 초대 선물: 퀸 모드 3일 👑'
});
