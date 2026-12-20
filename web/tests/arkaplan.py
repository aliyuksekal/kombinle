import sys, os; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from ortak import *
# Arka plan silme: telefonun modeli henüz inmediyse "birazdan tekrar dene" denir, hata raporuna yazılmaz
KOK = os.path.dirname(os.path.abspath(__file__))
_ust = open(os.path.join(KOK, 'parcasec.py')).read().split('with sync_playwright')[0]
exec(_ust[:_ust.index('SAY = ')] if 'SAY = ' in _ust else _ust.split('def ac_sayfa')[0])
import re
SAHTE = SAHTE.replace("arkaSil: (req) => yanit(req, {ok: false})", "arkaSil: (req) => yanit(req, {ok: false, hata: window.__arkaNeden || 'model'})", 1)
assert "window.__arkaNeden" in SAHTE

with sync_playwright() as pw:
    o = Oturum(pw, hava=met_yanit(taban=14)); o.ctx.add_init_script(SAHTE); p = o.ac()
    p.click('text=Başla'); p.wait_for_timeout(800)
    p.evaluate("window.__mod.tekParca = true")
    import random
    from PIL import Image as _I
    random.seed(3); im = _I.new('RGB', (800, 800))
    im.putdata([(random.randrange(256), random.randrange(256), random.randrange(256)) for _ in range(800 * 800)])
    yol = os.path.join(EKRAN, '_karisik.jpg'); im.save(yol, quality=90)
    p.set_input_files('#dosyaSec', [yol]); p.wait_for_selector('.sayfa.acik .buyuk-resim', timeout=20000); p.wait_for_timeout(500)
    p.evaluate("window.__uyar = []; const w = console.warn; console.warn = function () { window.__uyar.push([].join.call(arguments, ' ')); return w.apply(console, arguments); }")
    s = p.locator('.sayfa.acik').last
    s.locator('button', has_text='Arka planı sil').click(); p.wait_for_timeout(3000)
    ok('modeli iniyor' in p.inner_text('#tost'), 'model inmediyse "birazdan tekrar dene" denildi: ' + p.inner_text('#tost'))
    ok(not any('kesilemedi' in u or 'model' in u for u in p.evaluate('window.__uyar')), 'beklenen sonuç hata olarak kaydedilmedi')
    p.wait_for_timeout(2500)
    p.evaluate("window.__arkaNeden = 'islem'")
    s.locator('button', has_text='Arka planı sil').click(); p.wait_for_timeout(3000)
    ok('ayrılamadı' in p.inner_text('#tost'), 'model hazır ama ayrılamadıysa sade zemin önerildi')
    ok(not any('kesilemedi' in u for u in p.evaluate('window.__uyar')), 'bu da hata raporuna gitmedi')
    o.kapat()
ozet()
