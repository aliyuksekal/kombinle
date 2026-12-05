import sys, os; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from ortak import *
# Arkadaşını getir: ayarlardaki davet sayfası, kişisel link, kayıtta Play'den gelen kodun gönderilmesi.
ORTAK = r"""window.__api = []; window.__paylas = [];
const yanit = (req, d) => setTimeout(() => window.dispatchEvent(new CustomEvent('kbyerel', {detail: Object.assign({req}, d)})), 40);
window.KombinleNative = {
  konum: req => yanit(req, {ok: true, lat: 41.01, lon: 28.97, ad: 'İstanbul'}), konumAyarlari: () => {},
  surum: () => '1.0.30', cubuk: () => {}, dinle: req => yanit(req, {ok: false}), etiketle: req => yanit(req, {ok: true, etiketler: []}),
  arkaSil: req => yanit(req, {ok: false}), dosyaKaydet: req => yanit(req, {ok: true}),
  odemeSorgula: req => yanit(req, {ok: true, products: []}), odemeAl: req => yanit(req, {ok: false}),
  odemeSahip: () => '[]', odemeGeriYukle: req => yanit(req, {ok: true, owned: []}), jetonTeslim: () => 0,
  yzVar: () => true, oturumVar: () => window.__oturum !== false, oturumAyarla: () => { window.__oturum = true; }, sunucu: () => 'https://kombinle-api.ornek.workers.dev',
  davetKodu: () => 'fedcba987654', metinPaylas: (m, h) => window.__paylas.push(m),
  api: (req, yol, govde) => {
    const g = JSON.parse(govde); window.__api.push({yol, g});
    if (yol === '/v1/ben') return yanit(req, {ok: true, durum: 200, veri: {ok: true, hesap: window.__ben}});
    if (yol === '/v1/davetim') return yanit(req, {ok: true, durum: 200, veri: {ok: true, kod: 'abcdef012345', sayilan: 137, bekleyen: 4, odulAy: 1, omur: false, blok: 100, omurHedef: 1000, gun: 7, hediyeGun: 3}});
    if (yol === '/v1/kadi') return yanit(req, {ok: true, durum: 200, veri: {ok: true, uygun: true}});
    if (yol === '/v1/kayit') return yanit(req, {ok: true, durum: 200, veri: {ok: true, oturum: 'a'.repeat(64), kurtarma: 'ABCD-EFGH-JKLM', davetHediye: true,
      hesap: {ad: g.ad, eposta: g.eposta, kod: '111111111111', kadi: g.kadi, bio: '', yonetici: false, av: 0, pro: Date.now() + 3 * 86400000}}});
    yanit(req, {ok: false, durum: 404, veri: {ok: false, hata: 'yok'}});
  }
};"""
GIRISLI = "localStorage.setItem('kb_hesap', JSON.stringify({ad: 'Ayşe', eposta: 'ayse@ornek.com', kod: 'abcdef012345', kadi: 'ayse.test'})); window.__ben = {ad: 'Ayşe', eposta: 'ayse@ornek.com', kod: 'abcdef012345', kadi: 'ayse.test', yonetici: false, av: 0, pro: 0};"

with sync_playwright() as pw:
    for koyu in (False, True):
        o = Oturum(pw, koyu=koyu); o.ctx.add_init_script(GIRISLI + ORTAK); p = o.ac()
        p.click('text=Başla'); p.wait_for_timeout(600)
        p.click('nav.alt-menu button[data-sekme="ayarlar"]'); p.wait_for_timeout(400)
        p.click('text=Arkadaşını getir, Kraliçe Modu kazan'); p.wait_for_timeout(700)
        sy = p.locator('.sayfa.acik').last; m = sy.inner_text()
        ok('37' in m and '/ 100' in m and '63 arkadaş kaldı' in m, 'ilerleme: 137 sayılan → bu blokta 37/100, 63 kaldı')
        ok('Bekleyen' in m and '4' in m and '1 ay' in m and '137 / 1000' in m, 'bekleyen, kazanılan, ömür boyu hedefi')
        ok('referrer=davet%3Dabcdef012345' in m, 'kişisel davet linki Play referrer içeriyor')
        sy.locator('button:has-text("Linki paylaş")').click(); p.wait_for_timeout(200)
        pay = p.evaluate('window.__paylas')
        ok(len(pay) == 1 and 'referrer=davet%3Dabcdef012345' in pay[0] and '3 gün Kraliçe Modu' in pay[0], 'paylaşılan mesaj link ve hediye içeriyor')
        o.ekran('davet_' + ('koyu' if koyu else 'acik'), tam=False)
        ok(not [h for h in o.hatalar if 'pageerror' in h], 'sayfa hatası yok')
        o.kapat()

    # kayıt: Play'den gelen kod kendiliğinden dolar ve gönderilir, hediye bildirilir
    o = Oturum(pw); o.ctx.add_init_script("window.__oturum = false;" + ORTAK); p = o.ac()
    p.click('text=Başla'); p.wait_for_timeout(600)
    p.click('nav.alt-menu button[data-sekme="ayarlar"]'); p.wait_for_timeout(400)
    p.evaluate("(() => { const d = [...document.querySelectorAll('details')].find(x => x.querySelector('.seg')); if (d) d.open = true; })()")
    p.locator('.seg button:has-text("Kayıt ol")').first.click(); p.wait_for_timeout(300)
    kod = p.locator('input[aria-label="Davet kodu (isteğe bağlı)"]')
    ok(kod.input_value() == 'fedcba987654', 'davet kodu Play yönlendirmesinden doldu')
    p.locator('input[aria-label="Ad Soyad"]').first.fill("Zeynep")
    p.locator('input[type=email]').first.fill('zeynep@ornek.com')
    k = p.locator('.hesap-alan input').nth(1); 
    p.evaluate("""(() => { const i = [...document.querySelectorAll('.hesap-alan input')]; const ka = i.find(x => /kullanıcı/i.test(x.getAttribute('aria-label') || '')); if (ka) { ka.value = 'zeynep.k'; ka.dispatchEvent(new Event('input')); } })()""")
    for s in p.locator('input[type=password]').all(): s.fill('gizli-sifre-9')
    p.wait_for_timeout(700)
    p.locator('button.btn.ana:has-text("Kayıt ol")').last.click(); p.wait_for_timeout(1500)
    istek = [a for a in p.evaluate('window.__api') if a['yol'] == '/v1/kayit']
    ok(istek and istek[-1]['g'].get('davet') == 'fedcba987654', 'kayıtta davet kodu gönderildi: ' + str(istek[-1]['g'] if istek else None))
    ok(not [h for h in o.hatalar if 'pageerror' in h], 'kayıtta sayfa hatası yok: ' + str(o.hatalar[:3]))
    o.kapat()
ozet()
