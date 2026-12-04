// Google Play incelemesi için demo hesap: yoksa açar, sonra giriş yapılabildiğini doğrular.
// E-posta ve şifre GitHub gizlilerinden gelir; depoda ve günlükte yazılı değildir.
import crypto from 'node:crypto';

const SUNUCU = process.env.SUNUCU_URL;
const ANAHTAR = process.env.UYGULAMA_ANAHTARI;
const EPOSTA = process.env.INCELEME_EPOSTA;
const SIFRE = process.env.INCELEME_SIFRE;
if (!SUNUCU || !ANAHTAR || !EPOSTA || !SIFRE) { console.error('eksik ayar'); process.exit(1); }
if (SIFRE.length < 8) { console.error('INCELEME_SIFRE en az 8 karakter olmalı'); process.exit(1); }

// her çalıştırmada yeni bir "cihaz": uygulamadaki "bir cihaza bir hesap" kuralına takılmasın
const cihaz = crypto.randomBytes(32).toString('hex');

async function istek(islem, govde) {
  const veri = Buffer.from(JSON.stringify(govde));
  const zaman = String(Date.now());
  const ozet = crypto.createHash('sha256').update(veri).digest('hex');
  const imza = crypto.createHmac('sha256', ANAHTAR).update(cihaz + '.' + zaman + '.' + ozet).digest('hex');
  const r = await fetch(SUNUCU + '/v1/' + islem, {
    method: 'POST', body: veri,
    headers: { 'Content-Type': 'application/json', 'X-Cihaz': cihaz, 'X-Zaman': zaman, 'X-Imza': imza }
  });
  let j = {};
  try { j = await r.json(); } catch (e) { /* boş */ }
  return { durum: r.status, j };
}

const k = await istek('kayit', { ad: 'Google Review', eposta: EPOSTA, sifre: SIFRE });
console.log('kayıt:', k.durum, k.j.ok === true ? 'yeni hesap açıldı' : (k.j.hata || 'hesap zaten var'));
const g = await istek('giris', { eposta: EPOSTA, sifre: SIFRE });
console.log('giriş:', g.durum, g.j.ok === true ? 'BAŞARILI' : (g.j.hata || 'başarısız'));
if (g.j.ok !== true) process.exit(1);
