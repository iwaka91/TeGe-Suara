"""TeGe Suara: naskah jadi narasi bersuara (12 suara bawaan + suara sendiri), offline di laptop.

Server lokal kecil (hanya bisa dibuka dari laptop ini sendiri) + tampilan di browser.
Mesin suara: OmniVoice (k2-fsa), model berlisensi CC-BY-NC (non-komersial).
TeGe Suara ©2026 | totogutomo.com
"""
import base64
import hashlib
import io
import json
import os
import re
import shutil
import socket
import sys
import threading
import time
import traceback
import webbrowser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

VERSI = "1.2"
APP = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(APP)
PROYEK = os.path.join(ROOT, "hasil", "proyek_aktif")
POT = os.path.join(PROYEK, "potongan")
STATE_FILE = os.path.join(PROYEK, "proyek.json")
SUARA_SAYA = os.path.join(ROOT, "suara_saya")  # di luar folder app: aman saat app diperbarui
BAWAAN = os.path.join(APP, "suara")  # suara bawaan: app\suara\<id>\
SUARA_AWAL = "dani"
SR = 24000
PERKIRAAN_AWAL = 60.0  # detik per kalimat sebelum ada data nyata
KALIMAT_UJI = "Halo, ini contoh suara untuk TeGe Suara. Bagaimana, sudah mirip?"
MIN_DETIK, MAKS_DETIK = 4.0, 20.0

os.makedirs(POT, exist_ok=True)
os.makedirs(SUARA_SAYA, exist_ok=True)

kunci = threading.Lock()        # melindungi S
kunci_mesin = threading.Lock()  # satu pekerjaan suara pada satu waktu
S = {
    "mesin": "menyiapkan",  # menyiapkan | siap | gagal
    "mesin_pesan": "Menyiapkan mesin suara…",
    "berjalan": False,
    "batal": False,
    "naskah": "",
    "suara": SUARA_AWAL,
    "pengaturan": {"kecepatan": 1.0, "jeda_kalimat": 0.25, "jeda_paragraf": 0.5},
    "items": [],
    "rata_detik": None,
    "narasi_siap": False,
    "durasi_narasi": 0.0,
    "pesan": "",
}
MODEL = {"model": None}
PROMPT = {}  # id suara -> prompt siap pakai


# ---------- suara ----------
def milik_pengguna(sid):
    return os.path.isdir(os.path.join(SUARA_SAYA, sid))


def berkas_suara(sid):
    if milik_pengguna(sid):
        d = os.path.join(SUARA_SAYA, sid)
        return os.path.join(d, "suara.wav"), os.path.join(d, "teks.txt")
    d = os.path.join(BAWAAN, sid)
    return os.path.join(d, "kunci_suara.wav"), os.path.join(d, "kunci_suara.txt")


def sid_sah(sid):
    return (bool(re.fullmatch(r"[a-z0-9-]{1,60}", sid or ""))
            and os.path.exists(berkas_suara(sid)[0]))


def suara_awal():
    """Suara cadangan bila suara terpilih tidak ada lagi."""
    return SUARA_AWAL if sid_sah(SUARA_AWAL) else next((s["id"] for s in daftar_suara()), SUARA_AWAL)


def daftar_bawaan():
    hasil = []
    if not os.path.isdir(BAWAAN):
        return hasil
    for sid in os.listdir(BAWAAN):
        info = os.path.join(BAWAAN, sid, "info.json")
        if not os.path.exists(info) or milik_pengguna(sid) or not sid_sah(sid):
            continue
        try:
            d = json.load(open(info, encoding="utf-8"))
            hasil.append({"id": sid, "nama": d.get("nama", sid), "bawaan": True,
                          "kelompok": d.get("kelompok", ""), "ket": d.get("ket", ""), "urut": d.get("urut", 99)})
        except Exception:
            pass
    return sorted(hasil, key=lambda x: (x["urut"], x["nama"]))


def daftar_suara():
    hasil = daftar_bawaan()
    for sid in sorted(os.listdir(SUARA_SAYA)):
        info = os.path.join(SUARA_SAYA, sid, "info.json")
        if os.path.exists(info) and sid_sah(sid):
            try:
                d = json.load(open(info, encoding="utf-8"))
                hasil.append({"id": sid, "nama": d.get("nama", sid), "bawaan": False,
                              "durasi": d.get("durasi"), "dibuat": d.get("dibuat", 0)})
            except Exception:
                pass
    return hasil


def nama_suara(sid):
    return next((s["nama"] for s in daftar_suara() if s["id"] == sid), sid)


def ambil_prompt(sid):
    if sid not in PROMPT:
        wav, txt = berkas_suara(sid)
        PROMPT[sid] = MODEL["model"].create_voice_clone_prompt(
            ref_audio=wav, ref_text=open(txt, encoding="utf-8").read().strip())
    return PROMPT[sid]


def rapikan_audio(b64):
    """Data WAV dari browser -> audio 24 kHz mono yang sudah dirapikan, atau pesan galat."""
    import numpy as np
    import soundfile as sf
    import librosa
    try:
        a, sr = sf.read(io.BytesIO(base64.b64decode(b64)), dtype="float32", always_2d=True)
    except Exception:
        return None, "Berkas suara tidak terbaca. Coba rekam ulang atau pakai file lain."
    a = a.mean(axis=1)
    if sr != SR:
        a = librosa.resample(a, orig_sr=sr, target_sr=SR)
    if a.size == 0 or float(np.max(np.abs(a))) < 0.01:
        return None, "Suara terlalu pelan atau kosong."
    a, _ = librosa.effects.trim(a, top_db=35)
    pad = np.zeros(int(0.15 * SR), np.float32)
    a = np.concatenate([pad, a, pad])
    durasi = len(a) / SR
    if durasi < MIN_DETIK:
        return None, f"Contoh suara terlalu pendek ({durasi:.0f} detik). Pakai 8–15 detik."
    if durasi > MAKS_DETIK:
        return None, f"Contoh suara terlalu panjang ({durasi:.0f} detik). Pakai 8–15 detik."
    a = (a / float(np.max(np.abs(a))) * 0.9).astype(np.float32)
    return a, None


def buat_id(nama):
    dasar = re.sub(r"[^a-z0-9]+", "-", nama.lower()).strip("-")[:40] or "suara"
    sid, n = dasar, 2
    while os.path.exists(os.path.join(SUARA_SAYA, sid)) or os.path.exists(os.path.join(BAWAAN, sid)):
        sid, n = f"{dasar}-{n}", n + 1
    return sid


# ---------- naskah ----------
def pecah(naskah, jeda_kalimat, jeda_paragraf):
    hasil = []
    paragraf = [p.strip() for p in re.split(r"\n\s*\n", naskah.strip()) if p.strip()]
    for pi, p in enumerate(paragraf):
        p = re.sub(r"\s+", " ", p)
        kal = [k.strip() for k in re.split(r"(?<=[.!?])\s+", p) if k.strip()]
        for ki, k in enumerate(kal):
            akhir = ki == len(kal) - 1 and pi < len(paragraf) - 1
            hasil.append({"teks": k, "jeda": jeda_paragraf if akhir else jeda_kalimat})
    return hasil


def kode(teks, kecepatan, suara):
    dasar = f"{suara}|{float(kecepatan):.3f}|{teks}"
    return hashlib.sha1(dasar.encode("utf-8")).hexdigest()[:16]


def file_potongan(item):
    return os.path.join(POT, item["kode"] + ".wav")


def susun_items(naskah, peng, suara):
    items = []
    for i, b in enumerate(pecah(naskah, peng["jeda_kalimat"], peng["jeda_paragraf"]), 1):
        it = {"no": i, "teks": b["teks"], "jeda": b["jeda"], "kode": kode(b["teks"], peng["kecepatan"], suara)}
        it["status"] = "jadi" if os.path.exists(file_potongan(it)) else "menunggu"
        items.append(it)
    return items


def simpan_proyek():
    with kunci:
        data = {"naskah": S["naskah"], "pengaturan": S["pengaturan"], "rata_detik": S["rata_detik"],
                "suara": S["suara"]}
    with open(STATE_FILE, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=1)


def muat_proyek():
    if not os.path.exists(STATE_FILE):
        return
    try:
        data = json.load(open(STATE_FILE, encoding="utf-8"))
        S["naskah"] = data.get("naskah", "")
        S["pengaturan"].update(data.get("pengaturan", {}))
        S["rata_detik"] = data.get("rata_detik")
        S["suara"] = data.get("suara") if sid_sah(data.get("suara", "")) else suara_awal()
        S["items"] = susun_items(S["naskah"], S["pengaturan"], S["suara"]) if S["naskah"].strip() else []
        S["narasi_siap"] = bool(S["items"]) and all(i["status"] == "jadi" for i in S["items"]) \
            and os.path.exists(os.path.join(PROYEK, "narasi.wav"))
        if S["narasi_siap"]:
            import soundfile as sf
            S["durasi_narasi"] = sf.info(os.path.join(PROYEK, "narasi.wav")).duration
    except Exception:
        traceback.print_exc()


# ---------- mesin suara ----------
def siapkan_mesin():
    try:
        import torch
        from omnivoice import OmniVoice
        torch.set_num_threads(max(1, os.cpu_count() or 1))
        gpu = torch.cuda.is_available()
        MODEL["model"] = OmniVoice.from_pretrained("k2-fsa/OmniVoice", device_map="cuda:0" if gpu else "cpu",
                                                   dtype=torch.float16 if gpu else torch.float32)
        with kunci_mesin:
            ambil_prompt(S["suara"])
        with kunci:
            S["mesin"], S["mesin_pesan"] = "siap", "Mesin suara siap."
        print("Mesin suara siap.", flush=True)
    except Exception as e:
        traceback.print_exc()
        with kunci:
            S["mesin"] = "gagal"
            S["mesin_pesan"] = f"Mesin suara gagal dimuat: {e}. Coba jalankan ulang 'Pasang TeGe Suara'."


def gabung():
    import numpy as np
    import soundfile as sf
    potong, daftar, t = [], [], 0.0
    items = S["items"]
    for idx, it in enumerate(items):
        a, _ = sf.read(file_potongan(it), dtype="float32")
        a = a.reshape(-1)
        daftar.append(f"{it['no']:03d}\t{t:7.2f}\t{it['teks']}")
        jeda = np.zeros(int(SR * it["jeda"]) if idx < len(items) - 1 else 0, np.float32)
        potong += [a, jeda]
        t += (len(a) + len(jeda)) / SR
    hasil = np.concatenate(potong)
    hasil = hasil / (float(np.max(np.abs(hasil))) or 1.0) * 0.89
    sf.write(os.path.join(PROYEK, "narasi.wav"), hasil, SR)
    with open(os.path.join(PROYEK, "daftar_kalimat.txt"), "w", encoding="utf-8") as f:
        f.write(f"suara: {nama_suara(S['suara'])}\nno\tmulai(detik)\tkalimat\n" + "\n".join(daftar) + "\n")
    try:
        import lameenc
        enc = lameenc.Encoder()
        enc.set_bit_rate(192)
        enc.set_in_sample_rate(SR)
        enc.set_channels(1)
        enc.set_quality(2)
        pcm = (np.clip(hasil, -1, 1) * 32767).astype(np.int16).tobytes()
        with open(os.path.join(PROYEK, "narasi.mp3"), "wb") as f:
            f.write(enc.encode(pcm) + enc.flush())
    except Exception:
        traceback.print_exc()
    return len(hasil) / SR


def kerja():
    import soundfile as sf
    model = MODEL["model"]
    try:
        while True:
            with kunci:
                if S["batal"]:
                    S["pesan"] = "Dihentikan. Kalimat yang sudah jadi tetap tersimpan."
                    break
                sisa = [i for i in S["items"] if i["status"] != "jadi"]
                if not sisa:
                    break
                it = sisa[0]
                it["status"] = "dibuat"
                kec, sid = S["pengaturan"]["kecepatan"], S["suara"]
            t0 = time.time()
            with kunci_mesin:
                prompt = ambil_prompt(sid)
                audio = model.generate(text=it["teks"], language="id", voice_clone_prompt=prompt, speed=kec)[0]
            sf.write(file_potongan(it), audio, SR)
            lama = time.time() - t0
            with kunci:
                it["status"] = "jadi"
                r = S["rata_detik"]
                S["rata_detik"] = lama if r is None else r * 0.7 + lama * 0.3
            print(f"  kalimat {it['no']}/{len(S['items'])} jadi ({lama:.0f} dtk)", flush=True)
        with kunci:
            semua = bool(S["items"]) and all(i["status"] == "jadi" for i in S["items"])
        if semua:
            with kunci:
                S["pesan"] = "Menggabungkan narasi…"
            durasi = gabung()
            with kunci:
                S["narasi_siap"], S["durasi_narasi"] = True, durasi
                S["pesan"] = "Selesai."
    except Exception as e:
        traceback.print_exc()
        with kunci:
            S["pesan"] = f"Terjadi kesalahan: {e}"
            for i in S["items"]:
                if i["status"] == "dibuat":
                    i["status"] = "menunggu"
    finally:
        with kunci:
            S["berjalan"], S["batal"] = False, False
        simpan_proyek()


def mulai_kerja():
    with kunci:
        S["berjalan"], S["batal"], S["narasi_siap"] = True, False, False
        S["pesan"] = ""
    threading.Thread(target=kerja, daemon=True).start()


def status_json():
    with kunci:
        items = [{k: i[k] for k in ("no", "teks", "status")} for i in S["items"]]
        sisa = sum(1 for i in S["items"] if i["status"] != "jadi")
        rata = S["rata_detik"] or PERKIRAAN_AWAL
        hasil = {
            "versi": VERSI, "mesin": S["mesin"], "mesin_pesan": S["mesin_pesan"], "berjalan": S["berjalan"],
            "naskah": S["naskah"], "pengaturan": S["pengaturan"], "suara": S["suara"], "items": items,
            "total": len(items), "selesai": len(items) - sisa,
            "sisa_detik": round(sisa * rata), "perkiraan_per_kalimat": round(rata),
            "perkiraan_pasti": S["rata_detik"] is not None,
            "narasi_siap": S["narasi_siap"], "durasi_narasi": round(S["durasi_narasi"], 1),
            "pesan": S["pesan"],
        }
    hasil["daftar_suara"] = daftar_suara()
    return hasil


# ---------- server ----------
class Handler(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def kirim(self, kode_http, isi, jenis="application/json; charset=utf-8", nama_unduh=None):
        if isinstance(isi, (dict, list)):
            isi = json.dumps(isi, ensure_ascii=False).encode("utf-8")
        elif isinstance(isi, str):
            isi = isi.encode("utf-8")
        self.send_response(kode_http)
        self.send_header("Content-Type", jenis)
        self.send_header("Content-Length", str(len(isi)))
        self.send_header("Cache-Control", "no-store")
        if nama_unduh:
            self.send_header("Content-Disposition", f'attachment; filename="{nama_unduh}"')
        self.end_headers()
        self.wfile.write(isi)

    def kirim_file(self, path, jenis, nama_unduh=None):
        if not os.path.exists(path):
            return self.kirim(404, {"galat": "Berkas belum ada."})
        with open(path, "rb") as f:
            self.kirim(200, f.read(), jenis, nama_unduh)

    def baca_json(self):
        n = int(self.headers.get("Content-Length") or 0)
        return json.loads(self.rfile.read(n) or b"{}")

    def do_GET(self):
        u = urlparse(self.path)
        p, unduh = u.path, "unduh=1" in (u.query or "")
        if p in ("/", "/index.html"):
            return self.kirim_file(os.path.join(APP, "index.html"), "text/html; charset=utf-8")
        if p == "/api/status":
            return self.kirim(200, status_json())
        m = re.fullmatch(r"/audio/kalimat/(\d+)", p)
        if m:
            no = int(m.group(1))
            with kunci:
                it = next((i for i in S["items"] if i["no"] == no and i["status"] == "jadi"), None)
            if not it:
                return self.kirim(404, {"galat": "Kalimat belum jadi."})
            return self.kirim_file(file_potongan(it), "audio/wav")
        m = re.fullmatch(r"/audio/contoh/([a-z0-9-]+)", p)
        if m and sid_sah(m.group(1)):
            return self.kirim_file(berkas_suara(m.group(1))[0], "audio/wav")
        if p == "/audio/narasi.mp3":
            mp3 = os.path.join(PROYEK, "narasi.mp3")
            if os.path.exists(mp3):
                return self.kirim_file(mp3, "audio/mpeg", "narasi.mp3" if unduh else None)
            return self.kirim_file(os.path.join(PROYEK, "narasi.wav"), "audio/wav",
                                   "narasi.wav" if unduh else None)
        if p == "/unduh/daftar_kalimat.txt":
            return self.kirim_file(os.path.join(PROYEK, "daftar_kalimat.txt"), "text/plain; charset=utf-8",
                                   "daftar_kalimat.txt")
        self.kirim(404, {"galat": "Tidak ditemukan."})

    def do_POST(self):
        p = urlparse(self.path).path
        try:
            data = self.baca_json()
        except Exception:
            return self.kirim(400, {"galat": "Data tidak terbaca."})
        if p == "/api/batal":
            with kunci:
                S["batal"] = True
            return self.kirim(200, {"ok": True})
        with kunci:
            if S["mesin"] != "siap":
                return self.kirim(409, {"galat": "Mesin suara belum siap."})
            if S["berjalan"]:
                return self.kirim(409, {"galat": "Masih membuat suara. Tunggu atau hentikan dulu."})
        rute = {"/api/buat": self.api_buat, "/api/ulang": self.api_ulang,
                "/api/suara/pilih": self.api_pilih, "/api/suara/uji": self.api_uji,
                "/api/suara/tambah": self.api_tambah, "/api/suara/ganti_nama": self.api_ganti_nama,
                "/api/suara/hapus": self.api_hapus}
        if p in rute:
            try:
                return rute[p](data)
            except Exception as e:
                traceback.print_exc()
                return self.kirim(500, {"galat": f"Terjadi kesalahan: {e}"})
        self.kirim(404, {"galat": "Tidak ditemukan."})

    # --- narasi ---
    def api_buat(self, data):
        naskah = str(data.get("naskah", ""))
        if not naskah.strip():
            return self.kirim(400, {"galat": "Naskah masih kosong."})

        def angka(k, lo, hi, bawaan):
            try:
                return min(hi, max(lo, float(data.get(k, bawaan))))
            except (TypeError, ValueError):
                return bawaan
        peng = {"kecepatan": angka("kecepatan", 0.8, 1.2, 1.0),
                "jeda_kalimat": angka("jeda_kalimat", 0, 1, 0.25),
                "jeda_paragraf": angka("jeda_paragraf", 0, 2, 0.5)}
        with kunci:
            S["naskah"], S["pengaturan"] = naskah, peng
            S["items"] = susun_items(naskah, peng, S["suara"])
        simpan_proyek()
        mulai_kerja()
        self.kirim(200, {"ok": True})

    def api_ulang(self, data):
        no = int(data.get("no", 0))
        with kunci:
            it = next((i for i in S["items"] if i["no"] == no), None)
            if not it:
                return self.kirim(404, {"galat": "Kalimat tidak ditemukan."})
            try:
                os.remove(file_potongan(it))
            except FileNotFoundError:
                pass
            it["status"] = "menunggu"
        mulai_kerja()
        self.kirim(200, {"ok": True})

    # --- suara ---
    def api_pilih(self, data):
        sid = str(data.get("id", ""))
        if not sid_sah(sid):
            return self.kirim(404, {"galat": "Suara tidak ditemukan."})
        with kunci:
            S["suara"] = sid
            S["items"] = susun_items(S["naskah"], S["pengaturan"], sid) if S["naskah"].strip() else []
            S["narasi_siap"], S["pesan"] = False, ""
        simpan_proyek()
        self.kirim(200, {"ok": True})

    def api_uji(self, data):
        """Bacakan satu kalimat uji dengan contoh suara yang belum disimpan."""
        import soundfile as sf
        teks = str(data.get("teks", "")).strip()
        if not teks:
            return self.kirim(400, {"galat": "Isi dulu teks yang diucapkan di contoh suara."})
        a, galat = rapikan_audio(data.get("wav", ""))
        if galat:
            return self.kirim(400, {"galat": galat})
        sementara = os.path.join(ROOT, "hasil", "uji_suara.wav")
        sf.write(sementara, a, SR)
        with kunci_mesin:
            prompt = MODEL["model"].create_voice_clone_prompt(ref_audio=sementara, ref_text=teks)
            audio = MODEL["model"].generate(text=KALIMAT_UJI, language="id", voice_clone_prompt=prompt)[0]
        buf = io.BytesIO()
        sf.write(buf, audio, SR, format="WAV")
        self.kirim(200, buf.getvalue(), "audio/wav")

    def api_tambah(self, data):
        import soundfile as sf
        nama = re.sub(r"\s+", " ", str(data.get("nama", ""))).strip()[:40]
        teks = str(data.get("teks", "")).strip()
        if not nama:
            return self.kirim(400, {"galat": "Isi dulu nama suara."})
        if not teks:
            return self.kirim(400, {"galat": "Isi dulu teks yang diucapkan di contoh suara."})
        if data.get("setuju") is not True:
            return self.kirim(400, {"galat": "Centang dulu pernyataan izin dan non-komersial."})
        if any(s["nama"].lower() == nama.lower() for s in daftar_suara()):
            return self.kirim(400, {"galat": "Nama suara itu sudah ada. Pakai nama lain."})
        a, galat = rapikan_audio(data.get("wav", ""))
        if galat:
            return self.kirim(400, {"galat": galat})
        sid = buat_id(nama)
        d = os.path.join(SUARA_SAYA, sid)
        os.makedirs(d)
        sf.write(os.path.join(d, "suara.wav"), a, SR)
        open(os.path.join(d, "teks.txt"), "w", encoding="utf-8").write(teks + "\n")
        json.dump({"nama": nama, "durasi": round(len(a) / SR, 1), "dibuat": int(time.time())},
                  open(os.path.join(d, "info.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
        self.kirim(200, {"ok": True, "id": sid})

    def api_ganti_nama(self, data):
        sid = str(data.get("id", ""))
        nama = re.sub(r"\s+", " ", str(data.get("nama", ""))).strip()[:40]
        if not milik_pengguna(sid) or not sid_sah(sid):
            return self.kirim(400, {"galat": "Suara bawaan tidak bisa diganti namanya."})
        if not nama:
            return self.kirim(400, {"galat": "Nama tidak boleh kosong."})
        if any(s["nama"].lower() == nama.lower() and s["id"] != sid for s in daftar_suara()):
            return self.kirim(400, {"galat": "Nama suara itu sudah ada."})
        info = os.path.join(SUARA_SAYA, sid, "info.json")
        d = json.load(open(info, encoding="utf-8"))
        d["nama"] = nama
        json.dump(d, open(info, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
        self.kirim(200, {"ok": True})

    def api_hapus(self, data):
        sid = str(data.get("id", ""))
        if not milik_pengguna(sid) or not sid_sah(sid):
            return self.kirim(400, {"galat": "Suara bawaan tidak bisa dihapus."})
        shutil.rmtree(os.path.join(SUARA_SAYA, sid), ignore_errors=True)
        PROMPT.pop(sid, None)
        with kunci:
            if S["suara"] == sid:
                S["suara"] = suara_awal()
                S["items"] = susun_items(S["naskah"], S["pengaturan"], S["suara"]) if S["naskah"].strip() else []
                S["narasi_siap"] = False
        simpan_proyek()
        self.kirim(200, {"ok": True})


def cari_port(awal=8765):
    for port in range(awal, awal + 50):
        with socket.socket() as s:
            try:
                s.bind(("127.0.0.1", port))
                return port
            except OSError:
                continue
    raise SystemExit("Tidak ada port kosong.")


def main():
    muat_proyek()
    threading.Thread(target=siapkan_mesin, daemon=True).start()
    port = cari_port()
    server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    alamat = f"http://127.0.0.1:{port}/"
    print("=" * 60)
    print(f" TeGe Suara {VERSI} berjalan di", alamat)
    print(" JANGAN tutup jendela ini selama memakai TeGe Suara.")
    print(" Untuk keluar: tutup jendela ini.")
    print("=" * 60, flush=True)
    if "--tanpa-browser" not in sys.argv:
        threading.Timer(1.0, lambda: webbrowser.open(alamat)).start()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
