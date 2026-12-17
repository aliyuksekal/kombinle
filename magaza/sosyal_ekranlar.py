"""Mağaza için sosyal kısmın ekran görüntüleri (Keşfet, yorum etiketleme, A mı B mi, kişi arama, profil).

Kullanım:  python3 magaza/sosyal_ekranlar.py
Paylaşım resimleri uygulamanın örnek dolabından, uygulamanın kendi kolaj aracıyla üretilir; gerçek kişi fotoğrafı yoktur.
Çıktı:     web/tests/ekran/sy_*.png (gorseller.py bunları çerçeveler)
"""
import base64, json, os, re, sys
KOK = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(KOK, 'web', 'tests'))
from ortak import Oturum, met_yanit, sync_playwright, EKRAN

SUNUCU = 'https://kombinle-api.ornek.workers.dev'
SAHTE = open(os.path.join(KOK, 'web', 'tests', 'mesaj.py')).read().split('SAHTE = r"""')[1].split('"""')[0]
ELIF = {'ad': 'Elif Yılmaz', 'eposta': 'elif@ornek.com', 'kod': '0123456789ab', 'kadi': 'elif', 'yonetici': False, 'av': 0, 'pro': 1}
HESAP = "localStorage.setItem('kb_hesap', JSON.stringify(%s)); window.__ben = %s;" % (json.dumps(ELIF), json.dumps(ELIF))

KOMBINLER = [  # (kimlik, parçalar: grup -> (tür, renk))
    ('k1', {'ust': ('kazak', 'krem'), 'alt': ('kot', 'kot'), 'ayk': ('spor', 'beyaz'), 'aks': [('canta', 'taba')]}),
    ('k2', {'tek': ('elbise', 'yesil'), 'dis': ('hirka', 'bej'), 'ayk': ('babet', 'siyah')}),
    ('k3', {'ust': ('gomlek', 'acikmavi'), 'alt': ('kumas', 'siyah'), 'dis': ('blazer', 'siyah'), 'ayk': ('topuklu', 'pudra')}),
    ('k4', {'ust': ('bluz', 'pudra'), 'alt': ('etek', 'bordo'), 'ayk': ('bot', 'kahve'), 'aks': [('atki', 'gri')]}),
    ('k5', {'ust': ('sweat', 'gri'), 'alt': ('kot', 'kot'), 'dis': ('mont', 'lacivert'), 'ayk': ('spor', 'beyaz')}),
    ('k6', {'ust': ('tisort', 'beyaz'), 'alt': ('uzunetek', 'bej'), 'dis': ('tren', 'taba'), 'ayk': ('babet', 'siyah'), 'aks': [('esarp', 'pudra')]}),
]

KISILER = {
    'zeynep': ('bbbbbbbbbbbb', 'Zeynep Kaya'), 'selin': ('cccccccccccc', 'Selin Aydın'), 'merve': ('dddddddddddd', 'Merve Demir'),
    'ayse': ('eeeeeeeeeeee', 'Ayşe Çelik'), 'deniz': ('ffffffffffff', 'Deniz Arslan'), 'ece': ('aaaaaaaaaaab', 'Ece Şahin'),
}


def paylasim(no, kadi, resim, aciklama, etiket, begeni, yorum, dk, secki=0):
    kod, ad = KISILER[kadi]
    return {'id': resim + 'x' * (20 - len(resim)), 'takma': ad, 'kadi': kadi, 'av': 0, 'aciklama': aciklama, 'etiketler': etiket,
            'begeni': begeni, 'begenmeme': 0, 'yorum': yorum, 'zaman_dk': dk, 'benim': False, 'gizli': 0, 'gorunurluk': 'herkes',
            'yazar': kod, 'oy': 1 if no in (1, 3) else 0, 'secki': secki, 'takipte': 1 if kadi in ('zeynep', 'selin') else 0}


AKIS = [
    paylasim(1, 'zeynep', 'k1', 'Pazar kahvaltısı için rahat ama şık ☕', ['günlük', 'kahvaltı'], 128, 14, 42, 1),
    paylasim(2, 'selin', 'k3', 'Sunum günü kombinim 💼 Topuklu mu babet mi?', ['ofis', 'şık'], 96, 9, 95),
    paylasim(3, 'merve', 'k2', 'Bahar geldi, yeşil elbise zamanı 🌿', ['bahar', 'elbise'], 211, 23, 180, 1),
    paylasim(4, 'ece', 'k4', 'Bordo etek + pudra bluz, akşam yemeğine', ['akşam'], 74, 6, 260),
    paylasim(5, 'deniz', 'k5', 'Yağmurlu günler için', ['yağmur', 'günlük'], 58, 4, 400),
    paylasim(6, 'ayse', 'k6', 'Trençkot sezonu açıldı 🍂', ['sonbahar'], 143, 11, 620, 1),
]
YORUMLAR = [
    {'id': 'y1' + 'x' * 18, 'takma': 'Selin Aydın', 'metin': 'Bu kazak çok yakışmış 😍 @merve bak buna, senin kremle aynı!', 'dk': 30},
    {'id': 'y2' + 'x' * 18, 'takma': 'Merve Demir', 'metin': '@selin evet ya ikiz olmuşuz 😄 Çantayı nereden aldın Zeynep?', 'dk': 22},
    {'id': 'y3' + 'x' * 18, 'takma': 'Deniz Arslan', 'metin': 'Beyaz spor ayakkabı çok iyi tamamlamış 👌', 'dk': 12},
]
ANKETLER = [
    {'id': 'an1' + 'x' * 17, 'yazar': KISILER['selin'][0], 'takma': 'Selin Aydın', 'kadi': 'selin', 'av': 0, 'soru': 'Yarınki düğün için hangisi?', 'a': 38, 'b': 61, 'secim': 'b', 'dk': 50, 'ra': 'k2', 'rb': 'k4'},
    {'id': 'an2' + 'x' * 17, 'yazar': KISILER['deniz'][0], 'takma': 'Deniz Arslan', 'kadi': 'deniz', 'av': 0, 'soru': 'İş görüşmesine hangisiyle gideyim?', 'a': 72, 'b': 27, 'secim': '', 'dk': 140, 'ra': 'k3', 'rb': 'k5'},
]


def ek_sahte():
    js = 'const DK = 60000; const AKIS = %s; const YORUM = %s; const ANKET = %s; const KISI_L = %s;' % (
        json.dumps(AKIS, ensure_ascii=False), json.dumps(YORUMLAR, ensure_ascii=False), json.dumps(ANKETLER, ensure_ascii=False),
        json.dumps([{'kod': k, 'takma': a, 'kadi': kadi, 'av': 0, 'takipte': 1 if kadi in ('zeynep', 'selin') else 0,
                     'takipci': n, 'paylasim': m} for (kadi, (k, a)), n, m in zip(KISILER.items(), [1240, 860, 2310, 415, 190, 730], [48, 31, 77, 12, 9, 26])], ensure_ascii=False))
    js += r"""
    const zm = x => Object.assign({}, x, {zaman: Date.now() - x.zaman_dk * DK});
    if (yol === '/v1/akis') {
      let l = AKIS;
      if (g.sira === 'secki') l = AKIS.filter(x => x.secki);
      if (g.sira === 'takip') l = AKIS.filter(x => x.takipte);
      if (g.sira === 'kisi') l = AKIS.filter(x => x.yazar === g.kisi).concat(AKIS.filter(x => x.yazar !== g.kisi).map((x, i) => Object.assign({}, x, {id: x.id.slice(0, 2) + 'p' + i + 'x'.repeat(16), yazar: g.kisi})));
      return tamam({devam: false, liste: l.map(zm)});
    }
    if (yol === '/v1/yorumlar') return tamam({liste: YORUM.map(y => Object.assign({}, y, {zaman: Date.now() - y.dk * DK}))});
    if (yol === '/v1/anketler') return tamam({devam: false, liste: ANKET.map(a => Object.assign({}, a, {zaman: Date.now() - a.dk * DK, benim: false, gizli: 0, gorunurluk: 'herkes'}))});
    if (yol === '/v1/kisiler') { const q = (g.ara || '').toLowerCase(); return tamam({takipEdilen: 2, liste: g.mod === 'takip' ? KISI_L.slice(0, 2) : KISI_L.filter(k => !q || (k.takma + ' ' + k.kadi).toLowerCase().includes(q))}); }
    if (yol === '/v1/profilgor') { const k = KISI_L.find(x => x.kod === g.kod || x.kadi === g.kadi) || KISI_L[0];
      return tamam({profil: {kod: k.kod, takma: k.takma, kadi: k.kadi, bio: 'Minimal ve rahat kombinler 🤍 İstanbul', av: 0, takipci: k.takipci, takip: 184, paylasim: k.paylasim, takipte: k.takipte, benim: 0, dm: 1}}); }
    if (yol === '/v1/ben')"""
    return SAHTE.replace("\n    if (yol === '/v1/ben')", '\n' + js, 1).replace("if (yol === '/v1/reklamlar' || yol === '/v1/kisiler') return tamam({liste: []});", "if (yol === '/v1/reklamlar') return tamam({liste: []});")


def kolajlar(pw):
    """Örnek dolaptan, uygulamanın kolaj aracıyla paylaşım resimleri."""
    o = Oturum(pw, hava=met_yanit(taban=16))
    o.ctx.add_init_script('window.__mod = {};' + HESAP + SAHTE)
    # yalnız bu adım için: iç işlevlere erişilebilen, kısıtsız kopya (build.py'nin kaynak çıktısından)
    s = open(os.path.join(KOK, 'web', 'dist', 'kombinle-kaynak.html'), encoding='utf-8').read()
    s = re.sub(r'<meta http-equiv="Content-Security-Policy"[^>]*>', '', s, 1)
    i = s.rindex('\n})();\n</script>')
    s = s[:i] + '\nwindow.__ic = { S: S, kombinKolaji: kombinKolaji };' + s[i:]
    kopya = os.path.join(KOK, 'web', 'dist', 'kolaj-ic.html'); open(kopya, 'w', encoding='utf-8').write(s)
    p = o.p; p.goto('file://' + kopya)
    try: p.click('#acilis', timeout=3000)
    except Exception: pass
    p.wait_for_timeout(500)
    p.click('text=Örnek dolapla dene'); p.wait_for_selector('#istek'); p.wait_for_timeout(3500)
    sonuc = p.evaluate("""async (liste) => {
      const S = window.__ic.S, kombinKolaji = window.__ic.kombinKolaji;
      const bul = (tur, renk) => S.parcalar.find(p => p.tur === tur && p.renk === renk) || S.parcalar.find(p => p.tur === tur);
      const out = {};
      for (const [id, par] of liste) {
        const k = {};
        for (const [grup, v] of Object.entries(par)) k[grup] = grup === 'aks' ? v.map(x => bul(x[0], x[1])) : bul(v[0], v[1]);
        const c = await kombinKolaji(k, {alt: ''});
        out[id] = c ? c.toDataURL('image/jpeg', 0.9) : null;
      }
      return out;
    }""", KOMBINLER)
    o.kapat(); os.remove(kopya)
    yollar = {}
    for k, d in sonuc.items():
        assert d, k
        yol = os.path.join(EKRAN, 'kolaj_' + k + '.jpg')
        open(yol, 'wb').write(base64.b64decode(d.split(',', 1)[1])); yollar[k] = yol
    return yollar


def oturum(pw, resimler, koyu=False):
    o = Oturum(pw, koyu=koyu, hava=met_yanit(taban=16))
    def resim(route):
        u = route.request.url
        anahtar = None
        if '/v1/resim/' in u: anahtar = u.rsplit('/', 1)[1][:2]
        elif '/v1/anketresim/' in u:
            pid, harf = u.split('/v1/anketresim/')[1].split('/')[:2]
            a = [x for x in ANKETLER if x['id'] == pid][0]; anahtar = a['r' + harf[:1]]
        yol = resimler.get(anahtar)
        if yol: route.fulfill(status=200, body=open(yol, 'rb').read(), headers={'Content-Type': 'image/jpeg', 'Access-Control-Allow-Origin': '*'})
        else: route.fulfill(status=404, body='')
    o.ctx.route(SUNUCU + '/**', resim)
    o.ctx.add_init_script('window.__mod = {};' + HESAP + ek_sahte())
    p = o.ac(); p.click('text=Başla'); p.wait_for_timeout(900)
    p.click('nav.alt-menu button[data-sekme="kesfet"]'); p.wait_for_timeout(1500)
    return o, p


def kapat_ust(p):
    for _ in range(3):
        b = p.locator('.sayfa.acik .bas :is([aria-label="Kapat"],[aria-label="Geri"])')
        if not b.count(): break
        b.last.click(); p.wait_for_timeout(450)


with sync_playwright() as pw:
    r = kolajlar(pw)
    for koyu in (False, True):
        ek = '_koyu' if koyu else ''
        o, p = oturum(pw, r, koyu)
        # 1. Keşfet akışı
        p.evaluate('window.scrollTo(0, 0)'); p.wait_for_timeout(600)
        o.ekran('sy1_kesfet' + ek)
        # 2. Yorumlar ve @etiketleme
        k = p.locator('#toplulukAlani .g-akis').first
        k.locator('.g-yorum-btn').click(); p.wait_for_timeout(900)
        girdi = k.locator('.g-yorum-form input')
        girdi.click(); girdi.press_sequentially('Çok güzel olmuş @ze'); p.wait_for_timeout(900)
        k.locator('.g-yorum-form').evaluate("e => { const r = e.getBoundingClientRect(); window.scrollBy(0, r.bottom - innerHeight + 110); }"); p.wait_for_timeout(500)
        o.ekran('sy2_yorum' + ek)
        p.locator('h2').first.click(); p.wait_for_timeout(300)
        # 3. A mı B mi?
        p.evaluate('window.scrollTo(0, 0)'); p.wait_for_timeout(300)
        p.click('.g-haplar button:has-text("A mı B mi?")'); p.wait_for_timeout(1500)
        p.evaluate("() => { const e = document.querySelector('.g-haplar'); window.scrollTo(0, e.getBoundingClientRect().top + scrollY - 90); }"); p.wait_for_timeout(500)
        o.ekran('sy3_anket' + ek)
        # 4. Kişi arama
        p.evaluate('window.scrollTo(0, 0)'); p.wait_for_timeout(300)
        p.click('.ka-cubuk'); p.wait_for_timeout(700)
        p.locator('.ka-girdi').press_sequentially('e'); p.wait_for_timeout(1200)
        p.evaluate('document.activeElement && document.activeElement.blur()'); p.wait_for_timeout(400)
        o.ekran('sy4_ara' + ek)
        # 5. Profil
        p.locator('.ka-sonuc .tk-kisi, .ka-sonuc button').first.click(); p.wait_for_timeout(1800)
        o.ekran('sy5_profil' + ek)
        kapat_ust(p)
        # 6. Editör seçkisi
        p.evaluate('window.scrollTo(0, 0)')
        p.click('.g-kesfet-seg button:has-text("Editör seçkisi")'); p.wait_for_timeout(1500)
        o.ekran('sy6_secki' + ek)
        print(ek or '_acik', 'hatalar:', [h for h in o.hatalar if 'pageerror' in h][:3])
        o.kapat()
print('Hazır:', sorted(f for f in os.listdir(EKRAN) if f.startswith('sy')))
