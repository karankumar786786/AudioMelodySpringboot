"""One Melody redesign mockups: real Neon data + real ImageKit media -> static HTML screens."""
import pathlib, sys

OUT = pathlib.Path(sys.argv[1])

CSS = """
@import url('https://fonts.googleapis.com/css2?family=Plus+Jakarta+Sans:wght@500;600;700;800&family=Geist:wght@400;500;600&family=Geist+Mono:wght@500;600&display=block');
:root{--base:#0B0A10;--surface:#15131C;--elev:#1E1B28;--hover:#2A2638;--b1:rgba(255,255,255,.08);--b2:rgba(255,255,255,.16);
--t1:#F5F3FA;--t2:#B4AEC4;--t3:#7D7790;--on:#0B0A10;--ember:#FFFFFF;--ember-soft:rgba(255,255,255,.10);--lav:#9B8CFF;
--ok:#3DD68C;--warn:#F5B544;--bad:#FF5470;--info:#5AA9FF}
*{box-sizing:border-box;margin:0;padding:0}
body{background:#050408;color:var(--t1);font-family:'Plus Jakarta Sans',sans-serif;-webkit-font-smoothing:antialiased}
.row{display:flex;align-items:center}.col{display:flex;flex-direction:column}.grow{flex:1;min-width:0}
.trunc{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.display{font-weight:800;font-size:48px;line-height:56px;letter-spacing:-.02em}
.h1{font-weight:700;font-size:32px;line-height:40px;letter-spacing:-.015em}
.h2{font-weight:700;font-size:22px;line-height:28px;letter-spacing:-.01em}
.h3{font-weight:600;font-size:17px;line-height:24px;letter-spacing:-.005em}
.body{font-weight:500;font-size:15px;line-height:22px}
.small{font-weight:500;font-size:13px;line-height:18px}
.cap{font-weight:700;font-size:11px;line-height:16px;letter-spacing:.08em;text-transform:uppercase}
.mono{font-family:'Geist Mono',monospace;font-weight:500;font-size:12px;line-height:16px}
.t2{color:var(--t2)}.t3{color:var(--t3)}.em{color:var(--ember)}.ok{color:var(--ok)}
.cover{background-size:cover;background-position:center;flex:none}
.circle{border-radius:50%;display:flex;align-items:center;justify-content:center;flex:none}
.chip{padding:7px 14px;border-radius:999px;background:var(--elev);font-size:13px;font-weight:500;white-space:nowrap}
.chip.on{background:var(--ember);color:var(--on)}.chip.out{background:none;border:1px solid var(--b2)}
svg{flex:none}
/* web */
.web{width:1440px;height:900px;display:flex;flex-direction:column;background:var(--base);overflow:hidden}
.wbody{flex:1;display:flex;gap:8px;padding:8px;min-height:0}
.side{width:248px;padding:20px 12px;display:flex;flex-direction:column;gap:4px;flex:none}
.logo{gap:10px;padding:0 0 20px 10px;white-space:nowrap}
.mark{width:34px;height:34px;border-radius:10px;background:#000;display:block;flex:none}
.nav{gap:12px;padding:10px 14px;border-radius:12px;color:var(--t2);font-size:15px;font-weight:500}
.nav.on{background:var(--elev);color:var(--t1)}
.main{flex:1;min-width:0;background:var(--surface);border-radius:20px;padding:24px 32px;display:flex;flex-direction:column;gap:24px;overflow:hidden}
.search{height:40px;border-radius:999px;border:1px solid var(--b2);background:rgba(255,255,255,.04);padding:0 14px 0 16px;gap:10px;color:var(--t3);font-size:15px}
.player{height:88px;border-top:1px solid var(--b1);padding:0 24px 0 20px;gap:24px;flex:none}
.track{height:4px;border-radius:2px;background:var(--hover);position:relative}
.track>i{position:absolute;left:0;top:0;bottom:0;border-radius:2px;background:var(--ember)}
.track>b{position:absolute;top:-4px;width:12px;height:12px;border-radius:50%;background:var(--t1)}
.rp{width:340px;flex:none;display:flex;flex-direction:column;gap:12px;overflow:hidden}
.rcard{background:var(--surface);border:1px solid var(--b1);border-radius:18px;padding:14px;display:flex;flex-direction:column;gap:10px}
.qp{flex:1;min-width:0;height:64px;background:var(--elev);border-radius:12px;overflow:hidden;gap:14px;padding-right:16px}
.card{width:200px;flex:none;background:var(--surface);border-radius:18px;padding:10px 10px 14px;display:flex;flex-direction:column;gap:6px}
.main .card{background:var(--elev)}
.trow{gap:14px;padding:8px 12px;border-radius:10px;height:56px}
.trow.on{background:var(--hover)}.trow.on .ttl{color:var(--ember)}
/* admin */
.adm{width:1440px;height:900px;display:flex;background:var(--base);font-family:'Geist',sans-serif;overflow:hidden}
.adm .side{width:240px;background:var(--surface);border-right:1px solid var(--b1)}
.adm .nav{font-size:14px;font-weight:400}.adm .nav.on{background:var(--ember-soft);color:var(--ember)}
.amain{flex:1;min-width:0;padding:28px 32px;display:flex;flex-direction:column;gap:24px}
.ah1{font-weight:600;font-size:24px;line-height:32px;letter-spacing:-.015em}
.ah2{font-weight:600;font-size:16px;line-height:24px}
.abody{font-size:14px;line-height:20px}
.alab{font-weight:500;font-size:12px;letter-spacing:.02em;color:var(--t3);text-transform:uppercase}
.panel{background:var(--surface);border:1px solid var(--b1);border-radius:14px;padding:18px 20px}
.stat{flex:1;background:var(--surface);border:1px solid var(--b1);border-radius:14px;padding:20px;display:flex;flex-direction:column;gap:6px}
.num{font-family:'Geist Mono',monospace;font-weight:600;font-size:28px;line-height:34px;letter-spacing:-.02em}
.tag{display:inline-flex;align-items:center;gap:6px;padding:4px 10px;border-radius:8px;font-size:13px;background:var(--elev);color:var(--t2);white-space:nowrap}
.tag.live{background:rgba(61,214,140,.14);color:var(--ok)}.tag.brand{background:var(--ember);color:var(--on)}
.btn{background:var(--ember);color:var(--on);font-weight:600;font-size:14px;padding:10px 16px;border-radius:10px;gap:8px}
.line{border-bottom:1px solid var(--b1)}
/* phone */
.phone{width:390px;height:844px;border-radius:44px;overflow:hidden;background:var(--base);display:flex;flex-direction:column;position:relative;flex:none;
 box-shadow:0 0 0 10px #1b1a20,0 0 0 11px #2c2a33,0 30px 80px rgba(0,0,0,.6)}
.status{padding:16px 30px 8px 32px;justify-content:space-between;font-weight:600;font-size:16px}
.pcontent{flex:1;min-height:0;overflow:hidden;display:flex;flex-direction:column}
.mnav{background:var(--surface);padding:12px 6px 22px;display:flex;justify-content:space-around}
.mnav>div{display:flex;flex-direction:column;align-items:center;gap:4px;font-size:12px;font-weight:600;color:var(--t2);width:64px}
.mnav .pill{width:56px;height:32px;border-radius:16px;display:flex;align-items:center;justify-content:center}
.mnav .on .pill{background:rgba(255,255,255,.16)}.mnav .on{color:var(--t1)}
.mini{margin:0 8px 8px;background:var(--elev);border-radius:14px;overflow:hidden}
.board{display:flex;gap:56px;padding:56px 64px;background:#050408}
.mslider{height:16px;border-radius:8px;position:relative}
"""

ICONS = {
 'music':'<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>',
 'expand':'<path d="M15 3h6v6M9 21H3v-6M21 3l-7 7M3 21l7-7"/>',
 'info':'<circle cx="12" cy="12" r="9"/><path d="M12 16v-4M12 8h.01"/>',
 'globe':'<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18"/>',
 'grid':'<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/>',
 'tv':'<rect x="3" y="4" width="18" height="13" rx="2"/><path d="M8 21h8M10 8.5v5l4-2.5z"/>',
 'eq':'<path d="M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3M1 14h6M9 8h6M17 16h6"/>',
 'gauge':'<path d="M12 14l4-4"/><path d="M3.3 19a10 10 0 1 1 17.4 0"/>',
 'lock':'<rect x="5" y="11" width="14" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/>',
 'home':'<path d="M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/>',
 'search':'<circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/>',
 'library':'<path d="M4 4v16M9 4v16M14 4.5l5.5 15"/>',
 'play':'<path d="M7 4.5v15l12.5-7.5z" fill="currentColor"/>',
 'pause':'<path d="M8 5v14M16 5v14"/>',
 'next':'<path d="M5 5l10 7-10 7z" fill="currentColor"/><path d="M19 5v14"/>',
 'prev':'<path d="M19 5 9 12l10 7z" fill="currentColor"/><path d="M5 5v14"/>',
 'heart':'<path d="M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.3a4.3 4.3 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z"/>',
 'heartf':'<path d="M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.3a4.3 4.3 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z" fill="currentColor"/>',
 'shuffle':'<path d="M16 3h5v5M4 20 21 3M21 16v5h-5M15 15l6 6M4 4l5 5"/>',
 'repeat':'<path d="m17 2 4 4-4 4"/><path d="M3 11V9a3 3 0 0 1 3-3h15"/><path d="m7 22-4-4 4-4"/><path d="M21 13v2a3 3 0 0 1-3 3H3"/>',
 'volume':'<path d="M11 5 6 9H2v6h4l5 4z"/><path d="M15.5 8.5a5 5 0 0 1 0 7M19 5a10 10 0 0 1 0 14"/>',
 'queue':'<path d="M3 6h13M3 12h13M3 18h9M19 14v7M15.5 17.5H22"/>',
 'lyrics':'<rect x="9" y="2" width="6" height="12" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v4"/>',
 'video':'<rect x="2" y="6" width="14" height="12" rx="2"/><path d="m22 8-6 4 6 4z"/>',
 'upload':'<path d="M12 16V4M7 9l5-5 5 5M4 20h16"/>',
 'users':'<circle cx="9" cy="7" r="4"/><path d="M2 21v-1a7 7 0 0 1 14 0v1M16 3.5a4 4 0 0 1 0 7M22 21v-1a6 6 0 0 0-4-5.6"/>',
 'user':'<circle cx="12" cy="8" r="4"/><path d="M4 21v-1a8 8 0 0 1 16 0v1"/>',
 'chart':'<path d="M4 20V10M10 20V4M16 20v-7M22 20H2"/>',
 'disc':'<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="2.5"/>',
 'bell':'<path d="M6 8a6 6 0 0 1 12 0c0 7 3 8 3 8H3s3-1 3-8M10 21h4"/>',
 'plus':'<path d="M12 5v14M5 12h14"/>',
 'sparkle':'<path d="M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z"/>',
 'more':'<circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/>',
 'check':'<circle cx="12" cy="12" r="9"/><path d="m8 12 3 3 5-6"/>',
 'verified':'<path d="M12 2l2.4 2.1 3.2-.4.9 3.1 2.8 1.6-1.2 3 1.2 3-2.8 1.6-.9 3.1-3.2-.4L12 22l-2.4-2.1-3.2.4-.9-3.1-2.8-1.6 1.2-3-1.2-3 2.8-1.6.9-3.1 3.2.4z" fill="currentColor" stroke="none"/><path d="m8.5 12 2.5 2.5 4.5-5" stroke="#0B0A10"/>',
 'cast':'<path d="M2 8V6a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-6M2 12a9 9 0 0 1 8 8M2 16a5 5 0 0 1 4 4M2 20h.01"/>',
 'share':'<path d="M4 12v7a1 1 0 0 1 1 1h14a1 1 0 0 0 1-1v-7M16 6l-4-4-4 4M12 2v13"/>',
 'down':'<path d="m6 9 6 6 6-6"/>',
 'filter':'<path d="M3 5h18M6 12h12M10 19h4"/>',
 'clock':'<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
}

def ic(name, size=20, color='currentColor', sw=2):
    return (f'<svg width="{size}" height="{size}" viewBox="0 0 24 24" fill="none" stroke="{color}" style="color:{color}" '
            f'stroke-width="{sw}" stroke-linecap="round" stroke-linejoin="round">{ICONS[name]}</svg>')

def img(k): return f"background-image:url('media/{k}')"
def cover(k, s, r=8, extra=''): return f'<div class="cover" style="{img(k)};width:{s}px;height:{s}px;border-radius:{r}px;{extra}"></div>'
def btn_circle(s, icon, isz, bg='var(--ember)', color='var(--on)'):
    return f'<div class="circle" style="width:{s}px;height:{s}px;background:{bg}">{ic(icon, isz, color)}</div>'
def fmt(n): return f'{n:,}'

# ---------------- real data (Neon: one-melody-spring) ----------------
S = {  # key: (title, artist, album, duration, streams, genre, has_canvas)
 1:('Mujhko Rana Ji Maaf Karna','Alka Yagnik','Mujhko Mana Lena','5:54',58423,'Indian Pop',True),
 2:('Pucho Zara Pucho','Kumar Sanu, Alka Yagnik','Raja Hindustani','6:07',51754,'Bollywood, Romantic',True),
 3:('Yeh Bandhan Toh','Udit Narayan, Alka Yagnik','Karan Arjun','5:34',50726,'Bollywood',True),
 4:('Khal Nayak Ha Tu','Kavita Krishnamurthy, Vinod Rathod','Khal Nayak','7:23',47863,'Bollywood',True),
 5:('Dekha Ek Khwab','Kishore Kumar, Lata Mangeshkar','Silsila','4:27',44470,'Bollywood',True),
 6:('Dekhne Walon Ne','Udit Narayan, Alka Yagnik','Chori Chori Chupke Chupke','4:23',43425,'Bollywood, Romantic',True),
 7:('Tumsa Koi Pyaara','Kumar Sanu, Alka Yagnik','Khuddar','6:16',43389,'Bollywood, Romantic',True),
 8:('Tinku Jiya','Mamta Sharma, Javed Ali','Yamla Pagla Deewana','2:46',25755,'Bollywood',True),
 9:('Akhiya Milaoon','Udit Narayan, Alka Yagnik','Raja','5:36',25533,'Bollywood',False),
 10:('Falak Dekhu','Sonu Nigam','Garam Masala','5:13',25261,'Bollywood',False),
 11:('Humko Humise Chura Lo','Lata Mangeshkar, Udit Narayan','Mohabbatein','7:07',25179,'Bollywood, Romantic',True),
 12:('Main Pal Do Pal Ka Shayar Hoon','Mukesh','Kabhi Kabhie','2:21',25002,'Bollywood',True),
 13:('Deewana Kar Raha Hai','Javed Ali','Raaz 3','5:59',24945,'Bollywood, Romantic',True),
 14:('Aisa Deewana','Sonu Nigam','Dil Maange More','5:10',24561,'Bollywood, Romantic',True),
 15:('Guzarish','Javed Ali','Ghajini','5:47',24322,'Bollywood',False),
 16:('Main Yahaan Hoon','Udit Narayan','Veer-Zaara','4:57',22407,'Bollywood',True),
 22:('Tham Ke Baras','Kumar Sanu','Mere Mehboob','6:50',19497,'Bollywood',False),
 23:('Jhalak Dikhla Jaa','Himesh Reshammiya','Aksar','4:33',18557,'Bollywood',False),
}
JOBS = [('song17','Na Kajre Ki Dhar','Sadhana Sargam, Pankaj Udhas','7m 09s','11 Nov'),
        ('song18','Mercy','Badshah','9m 15s','8 Nov'),
        ('song19','Saturday Saturday','Indeep Bakshi, Akriti Kakkar, Badshah','9m 20s','8 Nov'),
        ('song20','Dance Basanto','Vishal Dadlani & Anushka Manchanda','1m 25s','8 Nov'),
        ('song21','Abhi Toh Party Suru Hui Ha','Badshah','7m 23s','8 Nov')]
PLAYLISTS = [(['up1.jpg','up2.jpg'],'Bd','Private · 2 songs'),(['up3.jpg','up4.jpg'],'Uber','Private · 2 songs'),(['up4.jpg'],'Nrs','Private · 1 song'),(['up5.jpg'],'Yy','Private · 1 song'),(['up2.jpg'],'Koi hg','Private · 1 song')]  # user_playlists (real)

def page(title, body, w, h):
    return (f'<!doctype html><html><head><meta charset="utf-8"><title>{title}</title><style>{CSS}'
            f'html,body{{width:{w}px;height:{h}px;overflow:hidden}}</style></head><body>{body}</body></html>')

# ---------------- web ----------------
def thumb(ks):
    if len(ks)==1: return cover(ks[0],40,8)
    return '<div class="row" style="width:40px;height:40px;border-radius:8px;overflow:hidden;flex:none">'+''.join(f'<div class="cover" style="{img(k)};width:20px;height:40px"></div>' for k in ks)+'</div>'


def player_right(lyrics_on=False, more_open=False):
    # mirrors audioFrontend PlayerRightControls (Zen Focus Mode removed)
    def b(icon, on=False):
        return (f'<span class="circle" style="width:32px;height:32px;border-radius:8px;{"background:rgba(255,255,255,.12);" if on else ""}color:{"var(--t1)" if on else "var(--t2)"};position:relative">{ic(icon,18)}'
                + ('<i style="position:absolute;bottom:2px;width:4px;height:4px;border-radius:50%;background:var(--t1)"></i>' if on else '') + '</span>')
    menu = ''
    if more_open:
        speeds = ''.join(f'<span class="mono" style="flex:1;text-align:center;padding:5px 0;border-radius:6px;{"background:var(--t1);color:#0B0A10" if r=="1x" else "background:rgba(255,255,255,.07);color:var(--t2)"}">{r}</span>' for r in ['0.75x','1x','1.25x','1.5x','2x'])
        menu = f'''<div class="col" style="position:absolute;right:0;bottom:52px;width:280px;padding:8px;border-radius:16px;background:#1C1926;border:1px solid var(--b2);box-shadow:0 20px 50px rgba(0,0,0,.6);gap:2px;z-index:5">
          <div class="row" style="gap:10px;padding:9px 10px;border-radius:10px">{ic("eq",16,"var(--t2)")}<span class="small grow" style="font-weight:600">Equalizer &amp; Visualizer</span></div>
          <div class="row" style="gap:10px;padding:9px 10px;border-radius:10px">{ic("clock",16,"var(--t2)")}<span class="small grow" style="font-weight:600">Sleep Timer</span><span class="mono t3" style="font-size:11px">Off</span></div>
          <div class="col" style="gap:8px;padding:9px 10px"><span class="row small t2" style="gap:8px;font-size:12px">{ic("gauge",13,"var(--t2)")}Playback Speed</span><div class="row" style="gap:4px">{speeds}</div></div>
          <div class="row" style="gap:8px;padding:9px 10px;border-top:1px solid var(--b1);border-bottom:1px solid var(--b1)"><i style="width:7px;height:7px;border-radius:50%;background:var(--ok);display:block"></i><span class="mono t2 grow" style="font-size:11px">Stream healthy · buffer 18s</span><span class="mono t3" style="font-size:11px">HLS</span></div>
          <div class="row" style="gap:10px;padding:9px 10px;border-radius:10px;background:rgba(255,255,255,.06)">{ic("share",16,"var(--t1)")}<span class="small grow" style="font-weight:600">Share Song Story Card</span></div>
        </div>'''
    quality = '<span class="row mono" style="gap:4px;padding:5px 9px;border-radius:8px;border:1px solid var(--b2);color:var(--t2);font-size:11px;white-space:nowrap;flex:none">Auto' + ic("down",12) + '</span>'
    vol = f'<span class="row" style="gap:8px;color:var(--t2)">{ic("volume",18)}<div class="track" style="width:76px"><i style="width:52px;background:var(--t1)"></i></div></span>'
    return (f'<div class="row" style="width:340px;gap:6px;justify-content:flex-end;position:relative">{b("tv")}{b("lyrics", lyrics_on)}{b("queue")}'
            f'<span style="width:4px"></span>{quality}<span style="width:6px"></span>{vol}{b("more", more_open)}{menu}</div>')

def web(active, main, main_style='', right=True, lyrics_on=False, more_open=False):
    navs = [('Home','home'),('Search','search'),('Your library','library'),('Shorts','video'),('Liked songs','heart')]
    nav = ''.join(f'<div class="row nav{" on" if l==active else ""}">{ic(i,22,"var(--ember)" if l==active else "currentColor")}<span>{l}</span></div>' for l,i in navs)
    pls = '<div class="row" style="gap:12px;padding:6px 10px;color:var(--t2)"><div class="circle" style="width:40px;height:40px;border-radius:8px;background:var(--elev)">'+ic('plus',20)+'</div><span class="body">Create playlist</span></div>' + ''.join(f'<div class="row" style="gap:12px;padding:6px 10px">{thumb(k)}<div class="col grow"><span class="body trunc">{a}</span><span class="row small t3" style="gap:4px">{ic("lock",12)}{b}</span></div></div>' for k,a,b in PLAYLISTS)
    player = f'''<div class="row player">
      <div class="row" style="width:340px;gap:14px">{cover("song1.jpg",56,10)}<div class="col grow"><span class="body trunc">Mujhko Rana Ji Maaf Karna</span><span class="small t2 trunc">Alka Yagnik · Mujhko Mana Lena</span></div>{ic("heartf",20,"var(--ember)")}</div>
      <div class="col grow" style="align-items:center;gap:8px">
        <div class="row" style="gap:22px">{ic("shuffle",18,"var(--t3)")}{ic("prev",20,"var(--t1)")}{btn_circle(40,"pause",18)}{ic("next",20,"var(--t1)")}{ic("repeat",18,"var(--ember)")}</div>
        <div class="row" style="gap:10px"><span class="mono t3">2:31</span><div class="track" style="width:520px"><i style="width:222px"></i><b style="left:216px"></b></div><span class="mono t3">5:54</span></div>
      </div>
      {player_right(lyrics_on, more_open)}
    </div>'''
    return f'''<div class="web"><div class="wbody">
      <div class="side"><div class="row logo"><img src="media/logo.png" class="mark" style="object-fit:cover;border:1px solid var(--b2)"><span class="h3">One Melody</span></div>{nav}
      <div class="cap t3" style="padding:24px 14px 8px">Your playlists</div>{pls}</div>
      <div class="main" style="{main_style}">{main}</div>{rpanel() if right else ''}</div>{player}</div>'''


def rpanel():
    sim = ''.join(f'<div class="col" style="width:96px;gap:6px;flex:none">{cover(f"song{n}.jpg",96,10)}<span class="small trunc" style="font-weight:600">{S[n][0]}</span><span class="small t3 trunc" style="font-size:12px">{S[n][1]}</span></div>' for n in [2,3,6,7])
    return f'''<div class="rp">
      <div class="rcard" style="padding:0;overflow:hidden;gap:0">
        <div class="col" style="height:292px;justify-content:space-between;padding:14px;background:linear-gradient(180deg,rgba(0,0,0,.55),rgba(0,0,0,0) 30%,rgba(0,0,0,0) 55%,rgba(21,19,28,1)),url('media/canvas1.gif') center/cover">
          <div class="row"><span class="small grow" style="font-weight:600">Song &amp; Artist Info</span><span class="row small" style="gap:6px;padding:3px 9px;border-radius:999px;background:rgba(0,0,0,.5)">{ic("video",13,"var(--ember)")}Canvas</span></div>
          <div class="col" style="gap:2px"><span class="h2 trunc">Mujhko Rana Ji Maaf Karna</span><span class="small t2">Alka Yagnik · <u>Mujhko Mana Lena</u></span></div></div>
        <div class="row" style="gap:10px;padding:10px 14px 14px"><span class="row small" style="gap:8px;padding:8px 14px;border-radius:999px;background:var(--t1);color:#0B0A10;font-weight:700">{ic("play",14,"#0B0A10")}Watch full video</span><div class="grow"></div>{ic("heartf",22,"var(--ember)")}{ic("plus",22,"var(--t2)")}</div></div>
      <div class="col" style="gap:10px;padding:2px 4px"><div class="row"><span class="h3 grow" style="font-size:15px">Similar songs</span><span class="row" style="gap:6px;color:var(--t3)"><span class="circle" style="width:26px;height:26px;background:var(--elev)">‹</span><span class="circle" style="width:26px;height:26px;background:var(--elev)">›</span></span></div>
        <div class="row" style="gap:10px;align-items:flex-start">{sim}</div></div>
      <div class="rcard"><span class="h3" style="font-size:15px">About the artist</span>
        <div class="row" style="gap:12px"><div class="cover" style="{img('artist4.jpg')};width:56px;height:56px;border-radius:50%;background-position:center 20%"></div><div class="col"><span class="h3">Alka Yagnik</span><span class="small t3">Artist · 6.8M followers</span></div><div class="grow"></div><span class="chip out" style="padding:5px 12px">Following</span></div>
        <span class="small t2" style="line-height:19px">Playback singer behind many of the biggest Hindi film songs of the 90s. 56 of her songs are on One Melody.</span></div>
      <div class="rcard"><div class="row" style="gap:8px">{ic("disc",15,"var(--ember)")}<span class="h3" style="font-size:15px">About the song</span></div>
        <span class="small t2" style="line-height:19px">From <b style="color:var(--t1);font-weight:600">Mujhko Mana Lena</b> · Indian Pop · Hindi · 5:54. Played 58,423 times — the most streamed song on One Melody.</span></div>
    </div>'''

def topbar(w=420, ph='Search songs, artists, lyrics…'):
    return f'''<div class="row" style="gap:12px"><div class="row search" style="width:{w}px"><span class="grow">{ph}</span>{ic("search",18,"var(--t1)")}</div>
      <div class="grow"></div>{ic("bell",22,"var(--t2)")}<div class="circle" style="width:36px;height:36px;background:var(--lav);color:var(--on);font-weight:700">K</div></div>'''

def sechead(t, r='Show all'):
    return f'<div class="row"><span class="h2 grow">{t}</span><span class="small t3">{r}</span></div>'

def card(k, t, s, size=180):
    return f'<div class="card" style="width:{size+20}px">{cover(k,size,12)}<span class="h3 trunc" style="margin-top:4px">{t}</span><span class="small t2 trunc">{s}</span></div>'

def trow(i, n, extra=None, on=False, k=None):
    t,a,al,d = S[n][0],S[n][1],S[n][2],S[n][3]
    third = extra if extra is not None else al
    return f'''<div class="row trow{" on" if on else ""}"><span class="mono t3" style="width:20px">{i}</span>{cover(k or f"song{n}.jpg",40,8)}
      <div class="col grow"><span class="body ttl trunc">{t}</span><span class="small t2 trunc">{a}</span></div>
      <span class="small t2 trunc" style="width:150px">{third}</span><span class="mono t3" style="width:36px;text-align:right">{d}</span></div>'''

def web_home(scroll=0):
    """Web home, mobile home jaisa hi order. scroll = kitna px neeche; search upar tika rehta hai."""
    def song(n):
        return f'<div class="col" style="flex:1;min-width:0;gap:8px">{cover(f"song{n}.jpg",136,10,"width:100%;height:auto;aspect-ratio:1")}<div class="col"><span class="body trunc" style="font-weight:600">{S[n][0]}</span><span class="small t2 trunc">{S[n][1]}</span></div></div>'
    def songs(ns): return '<div class="row" style="gap:14px;align-items:flex-start">' + ''.join(song(n) for n in ns) + '</div>'
    def sec(t, body): return f'<div class="col" style="gap:12px;flex:none">{sechead(t)}{body}</div>'
    # Shorts: lambe video card, click karo to Shorts page usi clip se khulta hai
    def short(k,n,pos='center'):
        return f'''<div class="col" style="flex:1;min-width:0;height:236px;border-radius:12px;padding:12px;justify-content:space-between;background:linear-gradient(180deg,rgba(11,10,16,.35),rgba(11,10,16,0) 28%,rgba(11,10,16,0) 50%,rgba(11,10,16,.92)),url('media/{k}') {pos}/cover">{ic("video",18,"#fff")}<div class="col"><span class="trunc" style="font-weight:600;font-size:14px;line-height:19px">{S[n][0]}</span><span class="trunc" style="font-size:12px;line-height:16px;color:rgba(255,255,255,.78)">{S[n][1]}</span></div></div>'''
    shorts = '<div class="row" style="gap:14px">' + ''.join(short(*a) for a in [('short1.jpg',1),('short2.jpg',5),('song11.jpg',11),('song16.jpg',16),('song12.jpg',12)]) + '</div>'
    arts = '<div class="row" style="gap:8px">' + ''.join(f'<div class="col" style="flex:1;align-items:center;gap:8px"><div class="cover" style="{img(k)};width:104px;height:104px;border-radius:50%;background-position:center 20%"></div><span class="small trunc" style="font-weight:600;max-width:120px">{n}</span></div>'
                   for k,n in [('artist4.jpg','Alka Yagnik'),('artist3.jpg','Sonu Nigam'),('artist5.jpg','Kumar Sanu'),('artist7.jpg','Udit Narayan'),('artist2.jpg','Atif Aslam'),('artist1.jpg','Arijit Singh')]) + '</div>'
    # Photo daayein apne size me; baayein usi photo ka kinara kheench kar bhara hai, taaki chehra zoom na ho
    hero = f'''<div style="position:relative;height:256px;border-radius:18px;overflow:hidden;flex:none">
        <div style="position:absolute;inset:0 399px 0 0;background:url('media/artist1.jpg') 0 -34px/24000px 482px"></div>
        <div style="position:absolute;inset:0 0 0 auto;width:400px;background:url('media/artist1.jpg') 0 -34px/400px 482px"></div>
        <div style="position:absolute;inset:0;background:linear-gradient(180deg,rgba(11,10,16,0) 30%,rgba(11,10,16,.9))"></div>
        <div class="row" style="position:absolute;inset:auto 24px 22px 24px;gap:12px;align-items:flex-end"><div class="col grow"><span class="small" style="color:rgba(255,255,255,.82)">Most followed artist</span>
          <span class="display" style="font-size:44px;line-height:52px">Arijit Singh</span></div>
        <span class="row" style="height:40px;padding:0 18px;margin-bottom:6px;border-radius:999px;border:1px solid rgba(255,255,255,.35);font-weight:600;font-size:14px">Follow</span>{btn_circle(52,"play",22,"#fff")}</div></div>'''
    line = 'border-bottom:1px solid var(--b1);' if scroll else ''
    main = f'''<div class="col" style="flex:none;margin:0 -32px;padding:0 32px 14px;{line}">{topbar(360)}</div>
      <div style="flex:1;min-height:0;overflow:hidden"><div class="col" style="gap:26px;margin-top:{(4 if not scroll else 0)-scroll}px">{hero}
        {sec("Jump back in", songs([2,3,6,4,7]))}{sec("Shorts for you", shorts)}{sec("Artists you love", arts)}{sec("Made for you", songs([14,9,8,23,22]))}</div></div>'''
    return web('Home', main, 'gap:0;padding-bottom:0')

def web_home_scrolled():
    return web_home(512)

def web_artist():
    pop = ''.join(trow(i+1, n, fmt(S[n][4])+' plays') for i,n in enumerate([1,2,3,6,7]))
    peers = ''.join(f'<div class="row" style="gap:12px"><div class="cover" style="{img(k)};width:56px;height:56px;border-radius:50%"></div><div class="col"><span class="h3">{n}</span><span class="small t3">{f} followers</span></div></div>'
                    for k,n,f in [('artist5.jpg','Kumar Sanu','5,930,421'),('artist7.jpg','Udit Narayan','3,892,710'),('artist1.jpg','Arijit Singh','14,520,800')])
    main = f'''<div class="row" style="margin:-24px -32px 0;padding:40px 32px 28px;gap:32px;align-items:flex-end;
        background:linear-gradient(180deg,#38334A 0%,var(--surface) 100%)">
        <div class="cover" style="{img('artist4.jpg')};width:200px;height:200px;border-radius:50%;background-position:center 20%;box-shadow:0 20px 50px rgba(0,0,0,.5)"></div>
        <div class="col" style="gap:8px"><div class="row" style="gap:6px">{ic("verified",20,"var(--info)",1.6)}<span class="small">Verified artist</span></div>
        <span class="display" style="font-size:60px;line-height:68px">Alka Yagnik</span>
        <span class="body t2">6,842,150 followers · 56 songs on One Melody</span></div></div>
      <div class="row" style="gap:18px">{btn_circle(56,"play",24)}{ic("shuffle",24,"var(--t2)")}<span class="chip out">Following</span>{ic("more",24,"var(--t2)")}</div>
      <div class="row" style="gap:32px;align-items:flex-start"><div class="col grow" style="gap:4px"><span class="h2" style="margin-bottom:8px">Popular</span>{pop}</div>
        </div>'''
    return web('Search', main)

def web_playlist():
    rows = ''.join(trow(i+1, n, on=(i==1)) for i,n in enumerate([14,16,22,23]))
    main = f'''<div class="col" style="height:372px;margin:-24px -32px 0;position:relative;flex:none;overflow:hidden;border-radius:20px 20px 0 0;
        background:linear-gradient(0deg,#000 0%,rgba(0,0,0,.72) 38%,rgba(0,0,0,0) 75%),linear-gradient(0deg,rgba(0,0,0,.1),rgba(0,0,0,.1)),url('media/plloop1.gif') center 30%/cover">
        <div style="padding:24px 32px 0">{topbar(360,"Search in Road Trip")}</div>
        <span class="row small" style="position:absolute;top:84px;right:32px;gap:6px;padding:5px 11px;border-radius:999px;background:rgba(0,0,0,.5);backdrop-filter:blur(8px)">{ic("video",14,"var(--t1)")}Loop video · 0:17</span>
        <div class="grow"></div>
        <div class="row" style="padding:0 32px 26px;gap:22px;align-items:flex-end">
          {cover("pl1.jpg",132,12,"box-shadow:0 12px 30px rgba(0,0,0,.6)")}
          <div class="col grow" style="gap:6px"><span class="cap" style="color:rgba(255,255,255,.8)">Public playlist</span>
            <span class="display" style="font-size:60px;line-height:64px">Road Trip</span>
            <span class="body" style="color:rgba(255,255,255,.8)">trip songs</span>
            <div class="row" style="gap:8px"><img src="media/logo.png" style="width:22px;height:22px;border-radius:6px"><span class="small" style="color:rgba(255,255,255,.8)"><b style="color:#fff;font-weight:600">One Melody</b> · 4 songs · 21 min</span></div></div></div>
      </div>
      <div class="row" style="gap:18px">{btn_circle(56,"play",24)}{ic("shuffle",24,"var(--t2)")}{ic("heartf",24,"var(--ember)")}{ic("plus",24,"var(--t2)")}{ic("more",24,"var(--t2)")}<div class="grow"></div><span class="small t3">Sort: Custom order</span></div>
      <div class="col" style="gap:2px;margin-top:-6px"><div class="row line" style="gap:14px;padding:0 12px 8px"><span class="mono t3" style="width:74px">#</span><span class="cap t3 grow">Title</span><span class="cap t3" style="width:150px">Album</span><span style="width:36px;display:flex;justify-content:flex-end">{ic("clock",16,"var(--t3)")}</span></div>{rows}</div>'''
    return web('Your library', main, 'gap:20px')

def web_now():
    # mirrors audioFrontend PlayerLyricsView + SyncedLyricsLines: blurred cover bg, left-aligned 36px lines,
    # active line white + glow + scale, others fade/blur by distance, active word glows
    def ln(txt, d):
        st = {1:'opacity:.55;filter:blur(.5px)',2:'opacity:.35;filter:blur(1.2px)'}.get(d,'opacity:.2;filter:blur(2px)')
        return f'<p style="font-weight:800;font-size:36px;line-height:46px;letter-spacing:-.02em;color:rgba(255,255,255,.7);{st}">{txt}</p>'
    words = ['The','line','being','sung','right','now']
    act = ''.join(f'<span style="display:inline-block;{"color:#fff" if i==3 else "color:rgba(255,255,255,.8)"}">{w}</span>' for i,w in enumerate(words))
    before = ['Placeholder lyric line far above','another line that was sung earlier','the line just before the current one']
    after = ['the next line is already waiting','and this one comes right after','a line further down the verse','chorus placeholder line here']
    body = ''.join(ln(t, len(before)-i) for i,t in enumerate(before))
    body += f'<div class="row" style="flex-wrap:wrap;gap:4px 12px;font-weight:800;font-size:36px;line-height:46px;letter-spacing:-.02em">{act}</div>'
    body += ''.join(ln(t, i+1) for i,t in enumerate(after))
    main = f'''<div style="position:absolute;inset:0;overflow:hidden">
        <div style="position:absolute;inset:-60px;background:url('media/song1.jpg') center/cover;filter:blur(80px) saturate(1.7);opacity:.45;transform:scale(1.25)"></div>
        <div style="position:absolute;inset:0;background:radial-gradient(ellipse 100% 85% at 50% 25%,rgba(176,80,48,.25) 0%,rgba(0,0,0,.6) 55%,rgba(0,0,0,.92) 100%)"></div></div>
      <div class="row" style="position:relative;padding:22px 28px 0;gap:12px">
        {cover("song1.jpg",44,8)}<div class="col grow"><span class="body" style="font-weight:700">Mujhko Rana Ji Maaf Karna</span><span class="small t2">Alka Yagnik · Lyrics</span></div>
        <span class="circle" style="width:36px;height:36px;background:rgba(255,255,255,.1)">{ic("share",17,"var(--t1)")}</span><span class="circle" style="width:36px;height:36px;background:rgba(255,255,255,.1)">{ic("down",20,"var(--t1)")}</span></div>
      <div class="col grow" style="position:relative;align-items:center;justify-content:center;overflow:hidden;padding:0 40px;
        -webkit-mask-image:linear-gradient(180deg,transparent 0%,#000 10%,#000 90%,transparent 100%)">
        <div class="col" style="width:100%;max-width:760px;gap:30px">{body}</div></div>
      <div class="row" style="position:relative;justify-content:center;padding:0 0 22px"><span class="row small" style="gap:8px;padding:9px 18px;border-radius:999px;background:rgba(255,255,255,.15);border:1px solid rgba(255,255,255,.25);font-weight:600;font-size:12px">{ic("repeat",14,"var(--t1)")}Sync lyrics</span></div>'''
    return web('Home', main, 'position:relative;padding:0;gap:0;background:#000;border:1px solid rgba(255,255,255,.1)', lyrics_on=True, more_open=True)

# ---------------- admin ----------------
def admin(active, main):
    navs = [('Dashboard','chart',''),('Songs','disc','324'),('Upload jobs','upload','447'),('Artists','users','8'),('Playlists','library','6'),('Shorts','video','0'),('Users','user','25'),('Catalog health','check','125')]
    nav = ''.join(f'<div class="row nav{" on" if l==active else ""}">{ic(i,22,"var(--ember)" if l==active else "currentColor")}<span class="grow">{l}</span><span class="mono t3">{b}</span></div>' for l,i,b in navs)
    return f'''<div class="adm"><div class="side"><div class="row logo"><img src="media/logo.png" class="mark" style="object-fit:cover;border:1px solid var(--b2)"><span class="ah2">One Melody</span><span class="tag" style="margin-left:4px">Admin</span></div>{nav}
      <div class="grow"></div><div class="row" style="gap:10px;padding:10px"><div class="circle" style="width:32px;height:32px;background:var(--lav);color:var(--on);font-weight:600">K</div><div class="col"><span class="abody">Karan</span><span class="mono t3">Superuser</span></div></div></div>
      <div class="amain">{main}</div></div>'''

def aheader(t, sub, ph):
    return f'''<div class="row" style="gap:12px"><div class="col" style="gap:4px"><span class="ah1">{t}</span><span class="abody t3">{sub}</span></div><div class="grow"></div>
      <div class="row search" style="width:320px;font-size:14px"><span class="grow">{ph}</span>{ic("search",16,"var(--t1)")}</div><div class="row btn">{ic("upload",16,"var(--on)")}Upload song</div></div>'''

def stat(l, v, d, c='t3'):
    return f'<div class="stat"><span class="alab">{l}</span><span class="num">{v}</span><span class="mono {c} trunc">{d}</span></div>'

def admin_dash():
    jobs = ''.join(f'''<div class="row{" line" if i<4 else ""}" style="gap:16px;padding:12px 0">
        <div class="row" style="width:290px;gap:12px">{cover(k+".jpg",40,8)}<div class="col grow"><span class="abody trunc">{t}</span><span class="mono t3 trunc">{a}</span></div></div>
        <div class="col grow" style="gap:6px"><div class="row" style="gap:4px">{"".join('<i style="flex:1;height:6px;border-radius:3px;background:var(--ok)"></i>' for _ in range(7))}</div><span class="mono t3">7/7 steps · {d}</span></div>
        <span class="mono t2" style="width:90px">{took}</span><span style="width:90px"><span class="tag live">● Live</span></span></div>''' for i,(k,t,a,took,d) in enumerate(JOBS))
    tops = ''.join(f'''<div class="row" style="gap:12px">{cover(f"song{n}.jpg",36,6)}<div class="col grow" style="gap:6px"><div class="row" style="gap:8px"><span class="abody grow trunc">{S[n][0]}</span><span class="mono t2">{fmt(S[n][4])}</span></div>
        <div class="track" style="height:5px"><i style="width:{S[n][4]/58423*100:.1f}%;background:{"var(--ember)" if n==1 else "var(--lav)"}"></i></div></div></div>''' for n in [1,2,3,4,5,6])
    main = f'''{aheader("Catalog overview","Live numbers from Neon · 324 songs, 8 artists, 6 playlists","Search songs, artists, jobs…")}
      <div class="row" style="gap:16px">{stat("Total streams","1,880,537","across 324 songs")}{stat("Most played","58,423","Mujhko Rana Ji Maaf Karna")}{stat("Upload jobs","447","all completed","ok")}{stat("Failed jobs","0","pipeline healthy","ok")}</div>
      <div class="row grow" style="gap:16px;align-items:stretch;min-height:0">
        <div class="panel grow col"><div class="row" style="gap:8px;padding-bottom:14px"><span class="ah2">Recent uploads</span><span class="tag">Inngest</span><div class="grow"></div><span class="mono t3">fetch · audio · video · canvas · features · index · finalize</span></div>
          <div class="row line" style="gap:16px;padding:8px 0"><span class="alab" style="width:290px">Song</span><span class="alab grow">Steps</span><span class="alab" style="width:90px">Took</span><span class="alab" style="width:90px">Status</span></div>{jobs}</div>
        <div class="panel col" style="width:380px;gap:14px"><span class="ah2">Most streamed</span>{tops}</div></div>'''
    return admin('Dashboard', main)

def admin_songs():
    genres = ''.join(f'<span class="tag{" brand" if i==0 else ""}">{g}</span>' for i,g in enumerate(['All genres · 324','Bollywood, Romantic · 118','Bollywood · 101','Pop, Hip-Hop · 44','Indian Pop · 19','Has canvas','Featured']))
    def r(n, last):
        t,a,al,d,st,g,cv = S[n]
        return f'''<div class="row{"" if last else " line"}" style="gap:16px;padding:9px 12px;{"background:var(--elev);border-radius:10px" if n==3 else ""}">
          <div class="row grow" style="gap:12px">{cover(f"song{n}.jpg",40,6)}<div class="col grow"><span class="abody trunc">{t}</span><span class="mono t3 trunc">{a}</span></div></div>
          <span class="abody t2 trunc" style="width:190px">{al}</span><span style="width:170px"><span class="tag">{g}</span></span>
          <span class="mono t2" style="width:60px">{d}</span><span class="mono" style="width:90px">{fmt(st)}</span>
          <span class="row mono t2" style="width:80px;gap:6px"><i style="width:8px;height:8px;border-radius:50%;background:{"var(--ok)" if cv else "var(--t3)"}"></i>{"Ready" if cv else "None"}</span>
          <span style="width:70px"><span class="tag live">● Live</span></span>{ic("more",20,"var(--t3)")}</div>'''
    rows = ''.join(r(n, n==10) for n in range(1,11))
    pages = ''.join(f'<span class="mono" style="padding:4px 10px;border-radius:6px;background:{"var(--ember-soft)" if p=="1" else "var(--elev)"};color:{"var(--ember)" if p=="1" else "var(--t2)"}">{p}</span>' for p in ['‹','1','2','3','…','33','›'])
    main = f'''{aheader("Songs","324 songs · 1,880,537 total streams · sorted by plays","Search title, artist, album…")}
      <div class="row" style="gap:8px">{genres}<div class="grow"></div><span class="row tag">{ic("filter",14)}More filters</span></div>
      <div class="panel col grow" style="padding:6px 8px 12px;min-height:0">
        <div class="row line" style="gap:16px;padding:10px 12px"><span class="alab grow">Song</span><span class="alab" style="width:190px">Album</span><span class="alab" style="width:170px">Genre</span><span class="alab" style="width:60px">Time</span><span class="alab" style="width:90px">Streams</span><span class="alab" style="width:80px">Canvas</span><span class="alab" style="width:70px">Status</span><span style="width:20px"></span></div>
        {rows}<div class="grow"></div><div class="row" style="padding:10px 12px 0;gap:6px"><span class="mono t3 grow">Showing 1–10 of 324</span>{pages}</div></div>'''
    return admin('Songs', main)

# ---------------- mobile ----------------
def mnav(sel):
    items = [('Home','home'),('Search','search'),('Shorts','video'),('Library','library'),('Profile','user')]
    return '<div class="mnav">' + ''.join(f'<div class="{"on" if i==sel else ""}"><div class="pill">{ic(n,22,"var(--t1)" if i==sel else "var(--t2)")}</div>{l}</div>' for i,(l,n) in enumerate(items)) + '</div>'

def status(dark=False):
    return f'<div class="row status"><span>9:41</span><span class="row" style="gap:6px"><i style="width:18px;height:11px;border-radius:2px;background:var(--t1);display:block;opacity:.9"></i><i style="width:26px;height:12px;border-radius:4px;border:1.5px solid var(--t1);display:block"></i></span></div>'

def mini():
    return f'''<div class="mini"><div class="row" style="gap:12px;padding:8px 14px 8px 8px">{cover("song1.jpg",42,8)}<div class="col grow"><span class="body trunc">Mujhko Rana Ji Maaf Karna</span><span class="small t2">Alka Yagnik</span></div>
      <span style="color:var(--t2)">{ic("cast",20)}</span>{ic("heartf",20,"var(--ember)")}{ic("pause",22,"var(--t1)")}</div><div style="height:2px;background:var(--hover)"><div style="width:43%;height:2px;background:var(--ember)"></div></div></div>'''

def mrow(k, t, a, right=''):
    return f'<div class="row" style="gap:12px;padding:6px 0">{cover(k,48,8)}<div class="col grow"><span class="body trunc">{t}</span><span class="small t2 trunc">{a}</span></div>{right}{ic("more",20,"var(--t3)")}</div>'

def phone(inner, bg=''):
    return f'<div class="phone" style="{bg}">{inner}</div>'

def m_home(scroll=0):
    """Mobile home. scroll = kitna px neeche. Rang sirf artwork se aata hai, UI kaala/grey hi rehta hai."""
    W = 'var(--t2)'
    def play(d, i):
        return f'<div class="circle" style="width:{d}px;height:{d}px;flex:none;background:#fff;color:var(--on);padding-left:2px"><svg width="{i}" height="{i}" viewBox="0 0 24 24" fill="currentColor"><path d="M7 4.5v15a1 1 0 0 0 1.5.85l12-7.5a1 1 0 0 0 0-1.7l-12-7.5A1 1 0 0 0 7 4.5z"/></svg></div>'
    def sec(title, body, right='<span class="small" style="color:var(--t2)">Show all</span>'):
        return f'''<div class="col" style="gap:10px"><div class="row" style="padding:0 16px"><span class="h2 grow" style="font-size:20px">{title}</span>{right}</div>
        <div style="padding-left:16px;overflow:hidden">{body}</div></div>'''

    # Upar ek hi line: avatar + mood chips. Alag mood section ki zarurat nahi
    chips = ''.join(f'<div class="row" style="height:34px;padding:0 15px;flex:none;border-radius:999px;font-weight:600;font-size:13px;{"background:#fff;color:var(--on)" if i==0 else "background:var(--elev)"}">{m}</div>' for i,m in enumerate(['All','Chill','Workout','Focus','Happy','Sad']))
    glass = 'background:rgba(11,10,16,.86);backdrop-filter:blur(24px);border-bottom:1px solid var(--b1)' if scroll else 'background:var(--base)'
    top = f'''<div style="position:absolute;inset:0 0 auto 0;z-index:3;{glass}">{status()}
      <div class="row" style="padding:2px 0 10px 16px;gap:8px;overflow:hidden"><div class="circle" style="width:34px;height:34px;flex:none;background:var(--lav);color:var(--on);font-weight:700;font-size:15px;margin-right:2px">K</div>{chips}</div></div>'''

    # Ek bada picture card
    hero = f'''<div class="col" style="margin:0 16px;height:220px;border-radius:16px;padding:14px;justify-content:flex-end;background:linear-gradient(180deg,rgba(11,10,16,0) 30%,rgba(11,10,16,.92)),url('media/artist1.jpg') 50% 18%/cover">
      <div class="row" style="gap:10px;align-items:flex-end"><div class="col grow"><span class="small" style="color:rgba(255,255,255,.8)">Most followed artist</span><span style="font-weight:800;font-size:30px;line-height:36px;letter-spacing:-.03em">Arijit Singh</span></div>
      <div class="row" style="height:34px;padding:0 14px;margin-bottom:5px;border-radius:999px;border:1px solid rgba(255,255,255,.35);font-weight:600;font-size:13px">Follow</div>{play(44,20)}</div></div>'''

    def song(n,w):
        return f'''<div class="col" style="width:{w}px;flex:none">{cover(f"song{n}.jpg",w,8)}<span class="trunc" style="font-weight:600;font-size:13px;line-height:18px;margin-top:6px">{S[n][0]}</span><span class="trunc" style="font-size:12px;line-height:16px;color:{W}">{S[n][1]}</span></div>'''
    jump = '<div class="row" style="gap:10px">' + ''.join(song(n,112) for n in [2,3,6,5]) + '</div>'
    made = '<div class="row" style="gap:10px">' + ''.join(song(n,146) for n in [14,16,7]) + '</div>'

    # Shorts: lambe video card, tap karo to Shorts tab usi clip se khulta hai
    def short(k,n):
        return f'''<div class="col" style="width:142px;height:232px;flex:none;border-radius:12px;padding:11px;justify-content:space-between;background:linear-gradient(180deg,rgba(11,10,16,.35),rgba(11,10,16,0) 28%,rgba(11,10,16,0) 52%,rgba(11,10,16,.9)),url('media/{k}') center/cover">{ic("video",18,"#fff")}<div class="col"><span class="trunc" style="font-weight:600;font-size:14px;line-height:19px">{S[n][0]}</span><span class="trunc" style="font-size:12px;line-height:16px;color:rgba(255,255,255,.78)">{S[n][1]}</span></div></div>'''
    shorts = '<div class="row" style="gap:10px">' + ''.join(short(k,n) for k,n in [('short1.jpg',1),('short2.jpg',5),('song11.jpg',11)]) + '</div>'

    arts = '<div class="row" style="gap:14px">' + ''.join(f'<div class="col" style="width:92px;flex:none;align-items:center;gap:7px">{cover(k,92,46)}<span class="trunc" style="max-width:92px;font-weight:600;font-size:13px">{n}</span></div>' for k,n in [('artist4.jpg','Alka Yagnik'),('artist3.jpg','Sonu Nigam'),('artist5.jpg','Kumar Sanu'),('artist7.jpg','Udit Narayan')]) + '</div>'

    body = f'''<div class="col" style="margin-top:{98-scroll}px;gap:22px;padding-bottom:170px;flex:none">
      {hero}
      {sec("Jump back in", jump)}
      {sec("Shorts for you", shorts)}
      {sec("Artists you love", arts)}
      {sec("Made for you", made)}</div>'''
    bottom = f'''<div class="mhb" style="position:absolute;inset:auto 0 0 0;z-index:3;padding-top:24px;background:linear-gradient(180deg,rgba(11,10,16,0),var(--base) 58%)">
      <style>.mhb .mini{{background:var(--hover);border:1px solid var(--b1)}}.mhb .mnav{{background:none;padding-top:2px}}</style>{mini()}{mnav(0)}</div>'''
    return phone(f'{top}<div class="pcontent">{body}</div>{bottom}')

def m_home_scrolled():
    return m_home(446)

def m_bg():
    # PlayerBackdrop: blurred artwork + dominant colour gradient
    return ("<div style=\"position:absolute;inset:0;overflow:hidden;z-index:0\"><div style=\"position:absolute;inset:-60px;background:url('media/song1.jpg') center/cover;filter:blur(60px) saturate(1.6);opacity:.55\"></div>"
            "<div style=\"position:absolute;inset:0;background:linear-gradient(180deg,rgba(120,40,24,.55) 0%,rgba(11,10,16,.55) 45%,#0B0A10 100%)\"></div></div>")

def m_topbar():
    return f'''<div class="row" style="padding:4px 18px 0;gap:10px;position:relative">{ic("down",26,"var(--t1)")}
      <div class="col grow" style="align-items:center"><span class="cap t2" style="font-size:10px">Playing from One Melody</span><span class="small" style="font-weight:600">Featured Collection</span></div>
      <span style="color:var(--t1)">{ic("queue",22)}</span><span style="color:var(--t1)">{ic("eq",21)}</span></div>'''

def m_controls():
    return f'''<div class="col" style="gap:6px"><div class="track" style="height:4px;background:rgba(255,255,255,.22)"><i style="width:43%;background:#fff"></i><b style="left:calc(43% - 6px)"></b></div>
        <div class="row"><span class="mono t2 grow">2:31</span><span class="mono t2">5:54</span></div></div>
      <div class="row" style="justify-content:space-between;padding:0 4px">{ic("shuffle",22,"var(--t1)")}{ic("prev",30,"var(--t1)")}{btn_circle(70,"pause",30)}{ic("next",30,"var(--t1)")}{ic("repeat",22,"var(--t2)")}</div>'''

def m_now():
    pill = ''.join(f'<span class="row small" style="gap:5px;padding:6px 13px;border-radius:999px;font-weight:600;{"background:#fff;color:#0B0A10" if i==0 else "color:var(--t2)"}">{ic("play",10,"#0B0A10") if i==0 else ""}{t}</span>' for i,t in enumerate(['Canvas','Artwork','Video']))
    canvas_bg = ("<div style=\"position:absolute;inset:0;z-index:0;background:linear-gradient(180deg,rgba(0,0,0,.72) 0%,rgba(0,0,0,.2) 28%,rgba(0,0,0,.4) 60%,rgba(18,18,18,.94) 88%,#121212 100%),url('media/canvas1.gif') center/cover\"></div>")
    inner = f'''{canvas_bg}<div class="col" style="position:relative;z-index:1;height:100%">{status()}{m_topbar()}
      <div class="row" style="justify-content:center;margin-top:14px"><div class="row" style="padding:3px;border-radius:999px;background:rgba(0,0,0,.35);border:1px solid rgba(255,255,255,.1)">{pill}</div></div>
      <div class="grow"></div>
      <div class="col" style="padding:0 24px 40px;gap:16px">
        <div class="row" style="gap:12px"><div class="col grow" style="min-width:0"><span class="h2 trunc">Mujhko Rana Ji Maaf Karna</span><span class="body t2">Alka Yagnik</span></div>
          <span style="color:var(--t1)">{ic("plus",26)}</span>{ic("heartf",26,"var(--t1)")}</div>
        {m_controls()}</div></div>'''
    return phone(inner, 'position:relative')

def m_now_details():
    lines = ''.join(f'<span style="font-weight:800;font-size:19px;line-height:27px;color:{c}">{t}</span>' for t,c in [('the line just before the current one','rgba(255,255,255,.45)'),('The line being sung right now','#fff'),('the next line is already waiting','rgba(255,255,255,.6)'),('and this one comes right after','rgba(255,255,255,.35)')])
    facts = ''.join(f'<div class="row" style="gap:12px;padding:9px 0;border-top:1px solid var(--b1)"><span style="color:var(--t2)">{ic(i,18)}</span><span class="small t2 grow">{k}</span><span class="small" style="font-weight:600">{v}</span></div>' for i,k,v in [('disc','Album','Mujhko Mana Lena'),('music','Genre','Indian Pop'),('globe','Language','Hindi'),('clock','Length','5:54')])
    inner = f'''{m_bg()}<div class="col" style="position:relative;z-index:1;height:100%">{status()}
      <div class="col" style="padding:6px 24px 0;gap:12px">
        <div class="row" style="gap:12px">{cover("song1.jpg",44,8)}<div class="col grow" style="min-width:0"><span class="body trunc" style="font-weight:700">Mujhko Rana Ji Maaf Karna</span><span class="small t2">Alka Yagnik</span></div>{ic("heartf",22,"var(--t1)")}</div>
        {m_controls()}</div>
      <div class="col" style="padding:18px 16px 0;gap:12px">
        <div class="col" style="padding:16px 18px;border-radius:20px;background:rgba(140,52,30,.55);gap:6px">
          <div class="row" style="gap:8px;margin-bottom:6px">{ic("music",16,"var(--t1)")}<span class="h3 grow" style="font-size:15px">Lyrics</span><span class="row" style="gap:5px;padding:4px 10px;border-radius:999px;background:rgba(0,0,0,.25);font-size:10px;font-weight:700;letter-spacing:.06em">{ic("expand",11,"var(--t1)")}FULL SCREEN</span></div>
          {lines}<span class="small" style="color:rgba(255,255,255,.55);margin-top:4px">Tap to open lyrics</span></div>
        <div class="col" style="border-radius:20px;background:var(--surface);overflow:hidden">
          <div class="col" style="height:150px;justify-content:space-between;padding:14px 16px;background:linear-gradient(180deg,rgba(0,0,0,.35),rgba(0,0,0,0) 40%,rgba(21,19,28,1)),url('media/artist4.jpg') center 22%/cover">
            <span class="h3" style="font-size:15px">About the Artist</span><span class="h2">Alka Yagnik</span></div>
          <div class="col" style="padding:10px 16px 14px;gap:8px"><span class="small t3">Artist · 6.8M followers</span><span class="small t2" style="line-height:19px">Playback singer behind many of the biggest Hindi film songs of the 90s.</span>
            <span class="row small" style="gap:6px;font-weight:600">View on Wikipedia{ic("share",13)}</span></div></div>
        <div class="col" style="border-radius:20px;background:var(--surface);padding:14px 16px;gap:4px"><div class="row" style="gap:8px;margin-bottom:6px">{ic("info",16,"var(--t1)")}<span class="h3" style="font-size:15px">About the Track</span></div>{facts}</div>
      </div></div>'''
    return phone(inner, 'position:relative')

def m_search():
    arts = ''.join(f'<div class="col" style="gap:6px;align-items:center;width:72px"><div class="cover" style="{img(k)};width:72px;height:72px;border-radius:50%"></div><span class="small trunc" style="max-width:76px">{n}</span></div>'
                   for k,n in [('artist1.jpg','Arijit Singh'),('artist4.jpg','Alka Yagnik'),('artist3.jpg','Sonu Nigam'),('artist2.jpg','Atif Aslam')])
    rec = ''.join(mrow(f'song{n}.jpg', S[n][0], S[n][1]) for n in [14,5,13])
    gs = [('Bollywood · Romantic',118,'#7A3552'),('Bollywood',101,'#3D5A8A'),('Pop & Hip-Hop',44,'#2E6E57'),('Indian Pop',19,'#6B5530')]
    tiles = ''.join('<div class="row" style="gap:10px">' + ''.join(f'<div class="col grow" style="height:84px;border-radius:14px;padding:12px 14px;background:{c}"><span class="h3">{g}</span><span class="small" style="color:rgba(255,255,255,.75)">{n} songs</span></div>' for g,n,c in gs[r*2:r*2+2]) + '</div>' for r in range(2))
    inner = f'''{status()}<div class="pcontent" style="padding:8px 18px 0;gap:16px"><span class="h1">Search</span>
      <div class="row" style="gap:10px;background:var(--t1);border-radius:14px;padding:14px 16px">{ic("search",20,"#0B0A10")}<span class="body grow" style="color:#7D7790">Songs, artists or a line of lyrics</span>{ic("sparkle",20,"#0B0A10")}</div>
      <span class="h3">Artists</span><div class="row" style="justify-content:space-between">{arts}</div>
      <span class="h3">Recent</span><div class="col">{rec}</div><span class="h3">Browse by genre</span><div class="col" style="gap:10px">{tiles}</div></div>{mnav(1)}'''
    return phone(inner)

def m_artist():
    pop = ''.join(mrow(f'song{n}.jpg', S[n][0], fmt(S[n][4])+' plays') for n in [1,2,3,6,7])
    inner = f'''<div class="col" style="height:340px;padding:0 20px 18px;justify-content:space-between;background:linear-gradient(180deg,rgba(0,0,0,.35),rgba(0,0,0,0) 40%,#0B0A10 100%),url('media/artist4.jpg') center 25%/cover">
        {status()}<div class="col" style="gap:4px"><div class="row" style="gap:6px">{ic("verified",18,"var(--info)",1.6)}<span class="small">Verified artist</span></div><span class="display">Alka Yagnik</span><span class="small t2">6,842,150 followers</span></div></div>
      <div class="pcontent" style="padding:12px 20px 0;gap:12px"><div class="row" style="gap:16px"><span class="chip out">Following</span>{ic("more",22,"var(--t2)")}<div class="grow"></div>{ic("shuffle",24,"var(--t2)")}{btn_circle(52,"play",22)}</div>
        <span class="h2">Popular</span><div class="col">{pop}</div></div>{mini()}{mnav(1)}'''
    return phone(inner)

def m_playlist():
    rows = ''.join(mrow(f'song{n}.jpg', S[n][0], S[n][1]) for n in [14,16,22,23])
    inner = f'''<div class="col" style="height:330px;flex:none;background:linear-gradient(0deg,#0B0A10 0%,rgba(11,10,16,.7) 35%,rgba(0,0,0,0) 70%,rgba(0,0,0,.45) 100%),url('media/plloop1.gif') 62% 30%/cover">
        {status()}<div class="row" style="padding:2px 18px;justify-content:space-between">{ic("down",26,"var(--t1)")}<span class="row small" style="gap:6px;padding:4px 10px;border-radius:999px;background:rgba(0,0,0,.5)">{ic("video",13,"var(--t1)")}Loop video</span></div>
        <div class="grow"></div>
        <div class="row" style="padding:0 20px 14px;gap:14px;align-items:flex-end">{cover("pl1.jpg",84,10,"box-shadow:0 10px 24px rgba(0,0,0,.6)")}
          <div class="col grow" style="gap:2px"><span class="cap" style="color:rgba(255,255,255,.8)">Public playlist</span><span class="h1">Road Trip</span><span class="small t2">trip songs · 4 songs · 21 min</span></div></div></div>
      <div class="pcontent" style="padding:4px 20px 0;gap:10px">
      <div class="row" style="gap:18px">{ic("heartf",24,"var(--ember)")}{ic("plus",24,"var(--t2)")}{ic("more",24,"var(--t2)")}<div class="grow"></div>{ic("shuffle",24,"var(--t2)")}{btn_circle(52,"play",22)}</div>
      <div class="col">{rows}</div></div>{mini()}{mnav(3)}'''
    return phone(inner)

def m_shorts():
    rail = ''.join(f'<div class="col" style="align-items:center;gap:4px">{ic(i,30,c)}<span class="small">{l}</span></div>' for i,l,c in [('heartf','44.5K','var(--ember)'),('queue','Add','var(--t1)'),('share','Share','var(--t1)'),('more','','var(--t1)')])
    inner = f'''{status()}<div class="row" style="gap:20px;justify-content:center"><span class="h3 t2">Following</span><span class="h3" style="border-bottom:2px solid var(--t1);padding-bottom:2px">For you</span></div>
      <div class="pcontent row" style="align-items:flex-end;padding:0 14px 16px 18px;gap:12px">
        <div class="col grow" style="gap:8px"><div class="row" style="gap:10px"><div class="cover" style="{img('song5.jpg')};width:36px;height:36px;border-radius:50%;border:2px solid var(--t1)"></div><span class="h3">Silsila · 1981</span><span class="chip out" style="padding:3px 10px">Follow</span></div>
          <span class="h2">Dekha Ek Khwab</span><span class="small t2">Kishore Kumar, Lata Mangeshkar</span>
          <span class="row small" style="gap:8px;align-self:flex-start;padding:6px 12px 6px 10px;border-radius:999px;background:rgba(0,0,0,.45)">{ic("disc",16,"var(--ember)")}Play full song</span></div>
        <div class="col" style="gap:22px;align-items:center">{rail}</div></div>{mnav(2)}'''
    return phone(inner, "background:linear-gradient(180deg,rgba(0,0,0,.4),rgba(0,0,0,0) 30%,rgba(0,0,0,.1) 65%,rgba(0,0,0,.85)),url('media/canvas2.gif') center/cover")

MOBILE = [('mobile-home','Home',m_home),('mobile-home-scrolled','Home · scrolled',m_home_scrolled),('mobile-now-playing','Now playing',m_now),('mobile-now-details','Now playing · scrolled',m_now_details),('mobile-search','Search',m_search),
          ('mobile-artist','Artist',m_artist),('mobile-playlist','Playlist',m_playlist),('mobile-shorts','Shorts',m_shorts)]


# ================= extra pages (real Neon data) =================
LIKED = [  # user_favourite_songs of the user with most likes (titles/covers only)
 ('lk1.jpg','Tum Dil Ki Dhadkan Mein','Kumar Sanu','Dhadkan','5:14'),
 ('lk2.jpg','O Soniya','Udit Narayan, Alka Yagnik','Ishq Hai Tumse','4:34'),
 ('lk3.jpg','Tumse Milna','Udit Narayan, Alka Yagnik','Tere Naam','4:37'),
 ('lk4.jpg','Subah Se Lekar Shaam Tak','Udit Narayan','Dard-e-Dil, Vol. 10','5:52'),
 ('lk5.jpg','Kasam Khake Kaho','Kumar Sanu, Alka Yagnik','Dil Hai Tumhaara','5:21'),
 ('lk6.jpg','Shikwa Nahin Kisi Se','Kumar Sanu','Naseeb','5:29'),
 ('lk7.jpg','Hothon Se Chhu Lo Tum','Jagat Singh','Prem Geet','4:54'),
 ('lk8.jpg','Mubarak Mubarak','Udit Narayan','Haan Maine Bhi Pyaar Kiya','7:03'),
 ('lk9.jpg','Chahun Main Ya Naa','Arijit Singh, Palak Muchhal','Aashiqui 2','4:00'),
 ('lk10.jpg','Mast Magan','Arijit Singh','2 States','3:44'),
 ('lk11.jpg','Kashmir Tu Main Kanyakumari','Arijit Singh','Chennai Express','3:42'),
 ('lk12.jpg','O Sahiba O Sahiba','Sonu Nigam, Kavita Krishnamurthy','Dil Hai Tumhaara','4:57'),
]

def lrow(i, it, on=False):
    k,t,a,al,d = it
    return f'''<div class="row trow{" on" if on else ""}"><span class="mono t3" style="width:20px">{i}</span>{cover(k,40,8)}
      <div class="col grow"><span class="body ttl trunc">{t}</span><span class="small t2 trunc">{a}</span></div>
      <span class="small t2 trunc" style="width:150px">{al}</span><span style="width:24px;display:flex;justify-content:center">{ic("heartf",16,"var(--t1)")}</span><span class="mono t3" style="width:36px;text-align:right">{d}</span></div>'''

def web_liked():
    rows = ''.join(lrow(i+1, it, on=(i==2)) for i,it in enumerate(LIKED[:7]))
    main = f'''<div class="row" style="margin:-24px -32px 0;padding:76px 32px 28px;gap:26px;align-items:flex-end;flex:none;
        background:linear-gradient(180deg,#4B3F86 0%,#2A2440 60%,var(--surface) 100%)">
        <div class="row" style="width:180px;height:180px;border-radius:16px;justify-content:center;flex:none;background:linear-gradient(135deg,#3B3552,#9B8CFF);box-shadow:0 16px 40px rgba(0,0,0,.45)">{ic("heartf",64,"#fff")}</div>
        <div class="col grow" style="gap:8px"><span class="cap t2">Playlist</span><span class="display" style="font-size:60px;line-height:66px">Liked songs</span>
          <span class="small t2"><b style="color:var(--t1);font-weight:600">Karan</b> · 12 songs · 59 min</span></div></div>
      <div class="row" style="gap:18px">{btn_circle(56,"play",24)}{ic("shuffle",24,"var(--t2)")}{ic("more",24,"var(--t2)")}<div class="grow"></div>
        <div class="row search" style="width:220px;height:34px;font-size:13px">{ic("search",15,"var(--t3)")}<span class="grow">Search in liked</span></div><span class="small t3">Recently added</span></div>
      <div class="col" style="gap:2px;margin-top:-6px"><div class="row line" style="gap:14px;padding:0 12px 8px"><span class="mono t3" style="width:74px">#</span><span class="cap t3 grow">Title</span><span class="cap t3" style="width:150px">Album</span><span style="width:24px"></span><span style="width:36px;display:flex;justify-content:flex-end">{ic("clock",16,"var(--t3)")}</span></div>{rows}</div>'''
    return web('Liked songs', main, 'gap:20px')

def web_search():
    tabs = ''.join(f'<span class="chip{" on" if i==0 else ""}">{t}</span>' for i,t in enumerate(['All','Songs','Artists','Playlists','Albums']))
    songs = ''.join(f'''<div class="row trow" style="height:52px;padding:6px 10px">{cover(f"song{n}.jpg",40,6)}<div class="col grow"><span class="body trunc">{S[n][0]}</span><span class="small t2 trunc">{S[n][1]}</span></div><span class="mono t3">{S[n][3]}</span></div>''' for n in [1,2,3,6])
    arts = ''.join(f'<div class="col" style="flex:1;align-items:center;gap:8px;padding:12px 6px;border-radius:14px"><div class="cover" style="{img(k)};width:96px;height:96px;border-radius:50%;background-position:center 20%"></div><span class="small" style="font-weight:600">{n}</span><span class="small t3" style="font-size:12px">Artist</span></div>'
                   for k,n in [('artist4.jpg','Alka Yagnik'),('artist7.jpg','Udit Narayan'),('artist5.jpg','Kumar Sanu'),('artist3.jpg','Sonu Nigam'),('artist1.jpg','Arijit Singh')])
    main = f'''<div class="row" style="gap:12px"><div class="row search" style="width:460px;border-color:var(--t1);color:var(--t1)">{ic("search",18,"var(--t1)")}<span class="grow">alka</span><span class="t3" style="font-size:20px">×</span></div><div class="grow"></div>{ic("bell",22,"var(--t2)")}<div class="circle" style="width:36px;height:36px;background:var(--lav);color:var(--on);font-weight:700">K</div></div>
      <div class="row" style="gap:8px">{tabs}</div>
      <div class="row" style="gap:24px;align-items:stretch">
        <div class="col" style="width:330px;flex:none;gap:12px"><span class="h2">Top result</span>
          <div class="col" style="flex:1;padding:20px;border-radius:16px;background:var(--elev);gap:14px">
            <div class="cover" style="{img('artist4.jpg')};width:104px;height:104px;border-radius:50%;background-position:center 20%"></div>
            <span class="h1" style="font-size:30px">Alka Yagnik</span>
            <div class="row" style="gap:8px"><span class="chip" style="background:rgba(255,255,255,.08);padding:4px 10px;font-size:12px">Artist</span><span class="small t3">6,842,150 followers · 56 songs</span></div></div></div>
        <div class="col grow" style="gap:12px"><span class="h2">Songs</span><div class="col" style="gap:2px">{songs}</div></div></div>
      <div class="col" style="gap:10px">{sechead("Artists")}<div class="row" style="gap:6px">{arts}</div></div>'''
    return web('Search', main, 'gap:20px')

def web_library():
    chips = ''.join(f'<span class="chip{" on" if i==0 else ""}">{t}</span>' for i,t in enumerate(['Playlists','Artists','Liked songs']))
    def tile(art, t, sub):
        return f'<div class="col" style="flex:1;min-width:0;gap:8px;padding:10px;border-radius:14px;background:var(--elev)">{art}<div class="col"><span class="body trunc" style="font-weight:600">{t}</span><span class="row small t3" style="gap:4px">{sub}</span></div></div>'
    def mosaic(ks):
        if len(ks)==1: return f'<div class="cover" style="{img(ks[0])};width:100%;aspect-ratio:1;border-radius:10px"></div>'
        return '<div class="row" style="width:100%;aspect-ratio:1;border-radius:10px;overflow:hidden">' + ''.join(f'<div class="cover" style="{img(k)};width:50%;height:100%"></div>' for k in ks) + '</div>'
    liked = '<div class="col" style="width:100%;aspect-ratio:1;border-radius:10px;padding:14px;justify-content:flex-end;background:linear-gradient(135deg,#3B3552,#9B8CFF)"><span class="h2">Liked songs</span><span class="small" style="color:rgba(255,255,255,.8)">12 songs</span></div>'
    r1 = tile(liked,'Liked songs',f'{ic("heartf",12)}Auto playlist') + ''.join(tile(mosaic(k), t, f'{ic("lock",12)}{b}') for k,t,b in PLAYLISTS[:4])
    r2 = tile(mosaic(PLAYLISTS[4][0]), PLAYLISTS[4][1], f'{ic("lock",12)}{PLAYLISTS[4][2]}') + tile(cover("pl1.jpg",10,10,"width:100%;height:auto;aspect-ratio:1"),'Road Trip',f'{ic("disc",12)}One Melody · saved') + tile(cover("pl2.jpg",10,10,"width:100%;height:auto;aspect-ratio:1"),'Bus Playlist',f'{ic("disc",12)}One Melody · saved') \
         + tile(f'<div class="cover" style="{img("artist4.jpg")};width:100%;aspect-ratio:1;border-radius:50%;background-position:center 20%"></div>','Alka Yagnik','Artist · following') \
         + tile(f'<div class="col" style="width:100%;aspect-ratio:1;border-radius:10px;border:1.5px dashed var(--b2);align-items:center;justify-content:center;gap:6px;color:var(--t2)">{ic("plus",28)}<span class="small">New playlist</span></div>','Create playlist','Private by default')
    main = f'''{topbar(360,"Search in your library")}
      <div class="row" style="gap:12px"><span class="h1 grow">Your library</span><div class="row" style="gap:8px">{chips}</div><span class="row small t3" style="gap:6px;margin-left:8px">{ic("grid",16)}Grid</span></div>
      <div class="row" style="gap:14px">{r1}</div><div class="row" style="gap:14px">{r2}</div>'''
    return web('Your library', main, 'gap:20px')

def web_shorts():
    rail = ''.join(f'<div class="col" style="align-items:center;gap:6px"><span class="circle" style="width:48px;height:48px;background:var(--elev)">{ic(i,22,"var(--t1)")}</span><span class="small t2">{l}</span></div>' for i,l in [('heart','Like'),('queue','Save'),('share','Share'),('more','More')])
    nxt = ''.join(f'<div class="cover" style="{img(k)};width:72px;height:128px;border-radius:12px;opacity:{o}"></div>' for k,o in [('canvas1.gif',1),('song5.jpg',.6),('song11.jpg',.4)])
    main = f'''<div class="row" style="height:100%;gap:28px;justify-content:center;align-items:center">
        <div class="col" style="width:240px;gap:14px;align-self:flex-start;padding-top:6px"><span class="h1">Shorts</span>
          <div class="row" style="gap:8px"><span class="chip on">For you</span><span class="chip">Following</span></div>
          <span class="small t3" style="line-height:19px">Short vertical clips linked to a song. Tap the sound to play the full track.</span>
          <span class="row small" style="gap:8px;margin-top:8px;padding:10px 12px;border-radius:12px;background:rgba(245,181,68,.12);color:var(--warn);line-height:18px">Sample feed: the shorts table is empty in Neon, so song canvases stand in.</span>
          <div class="col" style="gap:8px;margin-top:6px"><span class="cap t3">Up next</span><div class="row" style="gap:8px">{nxt}</div></div></div>
        <div class="col" style="width:392px;height:100%;border-radius:22px;overflow:hidden;justify-content:flex-end;padding:20px;gap:8px;flex:none;
          background:linear-gradient(180deg,rgba(0,0,0,.35),transparent 25%,transparent 60%,rgba(0,0,0,.85)),url('media/canvas2.gif') center/cover">
          <div class="row" style="gap:10px"><img src="media/logo.png" style="width:34px;height:34px;border-radius:50%;border:2px solid #fff"><span class="h3">One Melody</span><span class="chip out" style="padding:3px 10px;font-size:12px">Follow</span></div>
          <span class="body">Silsila vibes on a Tuesday night</span>
          <span class="row small" style="gap:8px;align-self:flex-start;padding:6px 12px 6px 6px;border-radius:999px;background:rgba(0,0,0,.5)">{cover("song5.jpg",22,11)}Dekha Ek Khwab · Kishore Kumar, Lata Mangeshkar</span>
          <div class="track" style="height:3px;margin-top:6px;background:rgba(255,255,255,.25)"><i style="width:38%;background:#fff"></i></div></div>
        <div class="col" style="gap:20px;align-items:center">{rail}</div>
        <div class="col" style="gap:10px;margin-left:10px"><span class="circle" style="width:44px;height:44px;background:var(--elev)">{ic("down",22,"var(--t1)").replace("<svg","<svg style='transform:rotate(180deg)'",1)}</span><span class="circle" style="width:44px;height:44px;background:var(--elev)">{ic("down",22,"var(--t1)")}</span></div>
      </div>'''
    return web('Shorts', main, 'padding:24px 32px', right=False)

# ---------------- admin extra ----------------
def thead(cols):
    return '<div class="row line" style="gap:16px;padding:10px 12px">' + ''.join(f'<span class="alab" style="{"flex:1" if w is None else f"width:{w}px;flex:none"}">{h}</span>' for h,w in cols) + '</div>'

def admin_jobs():
    tabs = f'<div class="row" style="padding:3px;border-radius:10px;background:var(--surface);border:1px solid var(--b1)"><span class="abody" style="padding:6px 14px;border-radius:8px;background:var(--elev)">Ingestion <span class="mono t3">447</span></span><span class="abody t2" style="padding:6px 14px">Cascade delete <span class="mono t3">3</span></span></div>'
    def stage(done):
        return '<div class="row" style="gap:3px">' + ''.join(f'<i style="width:14px;height:6px;border-radius:3px;display:block;background:{"var(--ok)" if done else "var(--hover)"}"></i>' for _ in range(7)) + '</div>'
    data = [('song17','Na Kajre Ki Dhar','Sadhana Sargam, Pankaj Udhas','6m 20s','7m 09s','1','11 Nov, 18:28'),
            ('song18','Mercy','Badshah','9m 06s','9m 15s','1','8 Nov, 07:07'),
            ('song19','Saturday Saturday','Indeep Bakshi, Akriti Kakkar, Badshah','9m 08s','9m 20s','1','8 Nov, 07:04'),
            ('song20','Dance Basanto','Vishal Dadlani & Anushka Manchanda','1m 16s','1m 25s','1','8 Nov, 06:58'),
            ('song21','Abhi Toh Party Suru Hui Ha','Badshah','7m 13s','7m 23s','1','8 Nov, 06:48')]
    rows = ''.join(f'''<div class="row line" style="gap:16px;padding:10px 12px"><div class="row" style="flex:1;gap:12px;min-width:0">{cover(k+".jpg",40,6)}<div class="col grow" style="min-width:0"><span class="abody trunc">{t}</span><span class="mono t3 trunc">{a}</span></div></div>
        <span style="width:110px"><span class="tag live">● Completed</span></span><span style="width:150px" class="col">{stage(True)}<span class="mono t3" style="font-size:11px;margin-top:4px">COMPLETED</span></span>
        <span class="mono t2" style="width:90px">{tr}</span><span class="mono" style="width:90px">{tot}</span><span class="mono t2" style="width:70px">{att}</span><span class="mono t3" style="width:110px">{c}</span><span style="width:20px">{ic("more",18,"var(--t3)")}</span></div>''' for k,t,a,tr,tot,att,c in data)
    main = f'''{aheader("Upload jobs","Catalog pipelines · Inngest workflow per upload","Search jobs, songs…")}
      <div class="row" style="gap:16px">{stat("Total jobs","447","since 17 Aug")}{stat("Completed","447","100% success","ok")}{stat("Failed","0","nothing to retry","ok")}{stat("Avg transcoding","28m","audio + video + canvas")}</div>
      <div class="row" style="gap:10px">{tabs}<div class="grow"></div><span class="tag">All statuses ▾</span><span class="tag">Newest first ▾</span></div>
      <div class="panel col grow" style="padding:4px 8px">{thead([("Song / Target",None),("Status",110),("Current stage",150),("Transcoding",90),("Total time",90),("Attempts",70),("Created at",110),("",20)])}{rows}
        <div class="grow"></div><div class="row" style="padding:10px 12px"><span class="mono t3 grow">Showing 1–5 of 447</span><span class="mono t3">‹ 1 2 3 … 90 ›</span></div></div>'''
    return admin('Upload jobs', main)

ARTISTS = [('artist1.jpg','Arjit singh','loved singger','14,520,800','66',True),('artist2.jpg','Atif Aslam','Best Lover','9,415,800','8',False),
           ('artist3.jpg','Sonu Nigam','Best Love Songs','8,145,261','11',False),('artist4.jpg','Alka Yagnik','alka','6,842,150','56',True),
           ('artist5.jpg','Kumar Sanu','kumar','5,930,421','26',True),('artist6.jpg','Rahat Fateh Ali Khan','Old','4,728,900','2',True),
           ('artist7.jpg','Udit Narayan','udit','3,892,710','61',True),('artist8.jpg','Agam Kumar Nigam','best hits','485,320','9',False)]

def admin_artists():
    def card(k,n,ab,f,s,short):
        warn = '<span class="row mono" style="gap:5px;color:var(--warn);font-size:11px">⚠ bio too short</span>' if short else '<span class="mono t3" style="font-size:11px">bio ok</span>'
        return f'''<div class="panel col" style="flex:1;min-width:0;padding:14px;gap:10px">
          <div class="row" style="gap:12px"><div class="cover" style="{img(k)};width:56px;height:56px;border-radius:50%;background-position:center 20%"></div><div class="col grow" style="min-width:0"><span class="ah2 trunc">{n}</span><span class="mono t3">{f} followers</span></div></div>
          <span class="abody t2 trunc">“{ab}”</span>
          <div class="row" style="gap:8px"><span class="tag live">● Active</span><span class="tag">{s} songs</span><div class="grow"></div>{warn}</div>
          <div class="row" style="gap:8px;padding-top:8px;border-top:1px solid var(--b1)"><span class="abody t2 grow">Discography →</span>{ic("more",18,"var(--t3)")}</div></div>'''
    r1 = ''.join(card(*a) for a in ARTISTS[:4]); r2 = ''.join(card(*a) for a in ARTISTS[4:])
    main = f'''<div class="row" style="gap:12px"><div class="col" style="gap:4px"><span class="ah1">Artists</span><span class="abody t3">8 artists · 50,960,362 total followers · sorted by followers</span></div><div class="grow"></div>
        <div class="row search" style="width:300px;font-size:14px"><span class="grow">Search artists…</span>{ic("search",16,"var(--t1)")}</div><div class="row btn">{ic("plus",16,"var(--on)")}Add artist</div></div>
      <div class="row" style="gap:10px;padding:12px 14px;border-radius:12px;background:rgba(245,181,68,.1);border:1px solid rgba(245,181,68,.25)"><span style="color:var(--warn)">⚠</span><span class="abody grow">5 artists have a one-word bio, and “Arjit singh” looks like a typo of Arijit Singh.</span><span class="abody" style="text-decoration:underline">Review</span></div>
      <div class="row" style="gap:14px">{r1}</div><div class="row" style="gap:14px">{r2}</div>
      <div class="panel col grow" style="gap:12px"><div class="row"><span class="ah2 grow">Followers by artist</span><span class="mono t3">artist_metadata.followers_count</span></div>
        {"".join(f'<div class="row" style="gap:12px"><span class="abody trunc" style="width:170px">{n}</span><div class="track grow" style="height:10px;border-radius:5px"><i style="width:{int(f.replace(",",""))/14520800*100:.1f}%;border-radius:5px;background:{"var(--t1)" if i==0 else "var(--lav)"}"></i></div><span class="mono t2" style="width:90px;text-align:right">{f}</span></div>' for i,(k,n,ab,f,s_,sh) in enumerate(ARTISTS))}</div>'''
    return admin('Artists', main)

def admin_playlists():
    pls = [('pl4.jpg','Bus Playlist','Bus driver playlist',3,False,'42,415','17 Aug'),('pl1.jpg','Road Trip','trip songs',4,True,'85,022','20 Aug'),
           ('pl3.jpg','Nostlgic','Old retro songs',0,False,'0','20 Aug'),('pl4.jpg','Barber','hair cutting playlist',0,False,'0','20 Aug'),
           ('pl5.jpg','Party','party playlist',0,False,'0','20 Aug'),('pl6.jpg',"90's Hits",'—',0,False,'0','16 Sep')]
    pls[0] = ('pl2.jpg',)+pls[0][1:]
    rows = ''.join(f'''<div class="row line" style="gap:16px;padding:10px 12px"><div class="row" style="flex:1;gap:12px;min-width:0">{cover(k,44,8)}<div class="col grow" style="min-width:0"><span class="abody">{n}</span><span class="mono t3 trunc">{d}</span></div></div>
        <span style="width:90px"><span class="tag live">● Active</span></span><span class="mono" style="width:70px;{"color:var(--warn)" if c==0 else ""}">{c}{" ⚠" if c==0 else ""}</span>
        <span class="row" style="width:110px;gap:6px">{('<span class="tag" style="padding:3px 7px">Cover</span>')}{('<span class="tag live" style="padding:3px 7px">Teaser</span>' if v else '')}</span>
        <span class="mono" style="width:90px">{s}</span><span class="mono t3" style="width:80px">{dt}</span><span style="width:20px">{ic("more",18,"var(--t3)")}</span></div>''' for k,n,d,c,v,s,dt in pls)
    main = f'''<div class="row" style="gap:12px"><div class="col" style="gap:4px"><span class="ah1">Playlists Studio</span><span class="abody t3">6 system playlists · 4 are empty · 1 has a teaser video</span></div><div class="grow"></div>
        <div class="row search" style="width:300px;font-size:14px"><span class="grow">Search playlists…</span>{ic("search",16,"var(--t1)")}</div><div class="row btn">{ic("plus",16,"var(--on)")}New playlist</div></div>
      <div class="row grow" style="gap:16px;align-items:stretch;min-height:0">
        <div class="panel col grow" style="padding:4px 8px">{thead([("Playlist",None),("Status",90),("Songs",70),("Assets",110),("Streams",90),("Created",80),("",20)])}{rows}</div>
        <div class="panel col" style="width:330px;gap:12px;padding:16px"><span class="ah2">Road Trip · teaser</span>
          <div class="cover" style="{img('plloop1.gif')};width:100%;aspect-ratio:16/9;border-radius:10px"></div>
          <div class="row" style="gap:8px"><span class="tag">0:17 loop</span><span class="tag">640×360</span><div class="grow"></div><span class="abody" style="color:var(--bad)">Remove video</span></div>
          <div class="col" style="gap:8px;padding-top:10px;border-top:1px solid var(--b1)"><span class="alab">Tracks</span>
          {"".join(f'<div class="row" style="gap:10px">{cover(f"song{n}.jpg",32,6)}<span class="abody grow trunc">{S[n][0]}</span><span class="mono t3">{S[n][3]}</span></div>' for n in [14,16,22,23])}</div></div></div>'''
    return admin('Playlists', main)

def admin_shorts():
    tabs = f'<div class="row" style="padding:3px;border-radius:10px;background:var(--surface);border:1px solid var(--b1)"><span class="abody" style="padding:6px 14px;border-radius:8px;background:var(--elev)">All shorts <span class="mono t3">0</span></span><span class="abody t2" style="padding:6px 14px">Reported only <span class="mono t3">0</span></span></div>'
    main = f'''<div class="row" style="gap:12px"><div class="col" style="gap:4px"><span class="ah1">Shorts</span><span class="abody t3">Moderate listener clips and post official ones</span></div><div class="grow"></div>
        <div class="row search" style="width:280px;font-size:14px"><span class="grow">Search captions…</span>{ic("search",16,"var(--t1)")}</div><div class="row btn">{ic("upload",16,"var(--on)")}Upload a short</div></div>
      <div class="row" style="gap:16px">{stat("Published","0","—")}{stat("Views","0","—")}{stat("Open reports","0","nothing to review","ok")}{stat("Who can post","Anyone","listeners + One Melody")}</div>
      <div class="row" style="gap:10px">{tabs}<div class="grow"></div><span class="tag">Posted by: Anyone ▾</span></div>
      <div class="panel col grow" style="padding:4px 8px">{thead([("Short",None),("Posted by",140),("Likes · Views · Reports",180),("Status",100),("Created",100)])}
        <div class="col grow" style="align-items:center;justify-content:center;gap:12px">
          <div class="circle" style="width:72px;height:72px;background:var(--elev)">{ic("video",32,"var(--t2)")}</div>
          <span class="ah2">No shorts yet</span><span class="abody t3" style="max-width:380px;text-align:center">Upload an official clip linked to a song, or wait for listeners to post. Reported clips show up in the Reported tab.</span>
          <div class="row btn" style="margin-top:6px">{ic("upload",16,"var(--on)")}Upload a short</div></div></div>'''
    return admin('Shorts', main)

def admin_users():
    users = [('9708bc5f','USER','5 Nov 2026',0,0,0),('bfe83e38','USER','5 Nov 2026',0,0,1),('1439e109','USER','4 Nov 2026',5,6,0),('0d49a5ba','USER','28 Oct 2026',1,1,0),
             ('3d8aecff','SUPER_ADMIN','2 Oct 2026',0,0,0),('2a3022df','USER','1 Oct 2026',0,0,0),('5126a47b','USER','13 Sep 2026',0,0,0),('4fc8010e','USER','13 Sep 2026',1,0,0)]
    cols = ['#9B8CFF','#3DD68C','#5AA9FF','#F5B544','#FF5FA2','#7A3552','#3D5A8A','#2E6E57']
    rows = ''.join(f'''<div class="row line" style="gap:16px;padding:9px 12px"><div class="row" style="flex:1;gap:12px"><div class="circle" style="width:34px;height:34px;background:{cols[i]};color:#0B0A10;font-weight:600">{uid[0].upper()}</div><div class="col"><span class="abody">user_{uid}</span><span class="mono t3">id {uid}…</span></div></div>
        <span class="mono t3" style="width:170px">•••• (hidden)</span><span style="width:120px"><span class="tag{" brand" if r!="USER" else ""}">{"Super admin" if r!="USER" else "User"}</span></span><span style="width:80px"><span class="tag live">● Active</span></span>
        <span class="mono t2" style="width:100px">{j}</span><span class="mono" style="width:70px">{p}</span><span class="mono" style="width:60px">{l}</span><span class="mono" style="width:60px">{d}</span><span style="width:20px">{ic("more",18,"var(--t3)")}</span></div>''' for i,(uid,r,j,p,l,d) in enumerate(users))
    bars = ''.join(f'<div class="col" style="flex:1;align-items:center;gap:6px;justify-content:flex-end"><span class="mono t2">{n}</span><i style="display:block;width:28px;height:{n*5}px;border-radius:6px;background:{"var(--t1)" if m=="Aug" else "var(--lav)"}"></i><span class="mono t3">{m}</span></div>' for m,n in [('Aug',10),('Sep',9),('Oct',3),('Nov',3)])
    main = f'''<div class="row" style="gap:12px"><div class="col" style="gap:4px"><span class="ah1">Users</span><span class="abody t3">25 accounts · emails hidden in this mockup</span></div><div class="grow"></div><div class="row search" style="width:300px;font-size:14px"><span class="grow">Search users…</span>{ic("search",16,"var(--t1)")}</div><div class="row btn" style="background:none;border:1px solid var(--b2);color:var(--t1)">{ic("repeat",16,"var(--t1)")}Refresh</div></div>
      <div class="row" style="gap:16px;align-items:stretch">{stat("Total users","25","all active","ok")}{stat("Admins","2","super admin role")}{stat("With playlists","21","user playlists total")}
        <div class="stat" style="flex:1.3"><span class="alab">Sign-ups by month</span><div class="row" style="gap:10px;height:86px;align-items:flex-end;margin-top:6px">{bars}</div></div></div>
      <div class="panel col grow" style="padding:4px 8px">{thead([("User",None),("Email",170),("Role",120),("Status",80),("Joined",100),("Playlists",70),("Likes",60),("Devices",60),("",20)])}{rows}</div>'''
    return admin('Users', main)

def admin_health():
    issues = [('Missing cover',0),('Missing genre',1),('No audio features',124),('No lyrics',0),('Not indexed','?')]
    chips = ''.join(f'<span class="tag{" brand" if n==124 else ""}">{t} · {n}</span>' for t,n in issues)
    data = [('hc1','Get Up Jawani','Honey Singh, Badshah','—',['Missing genre']),('hc2','Dil Ke Badle Sanam','Udit Narayan, Alka Yagnik','Bollywood, Romantic',['No audio features']),
            ('hc3','Zindagi Ki Talash Mein','Kumar Sanu','Bollywood',['No audio features']),('hc4','Tu Kal Chala Jayaga','Manhar Udhas, Mohammed Aziz','Bollywood',['No audio features']),
            ('hc5','Hum Tere Shahar Mein Aaye Hai','Gulam Ali','Classic Blues',['No audio features']),('hc6','Chandi Jaisa Rang Hai Tera','Pankaj Udhas','Indian Classical',['No audio features']),
            ('hc7','Aur Is Dil Mein','Asha Bhosle, Suresh Wadkar','Bollywood, Romantic',['No audio features']),('hc8','Tujhse Naraaz Nahin Zindagi','Anup Ghoshal','Bollywood',['No audio features'])]
    rows = ''.join(f'''<div class="row line" style="gap:16px;padding:9px 12px;{"background:var(--elev);border-radius:10px" if i<3 else ""}"><span class="circle" style="width:18px;height:18px;border-radius:5px;{"background:var(--t1)" if i<3 else "border:1.5px solid var(--b2)"}">{ic("check",14,"#0B0A10") if i<3 else ""}</span>
        <div class="row" style="flex:1;gap:12px;min-width:0">{cover(k+".jpg",40,6)}<div class="col grow" style="min-width:0"><span class="abody trunc">{t}</span><span class="mono t3 trunc">{a}</span></div></div>
        <span class="abody t2 trunc" style="width:170px">{g}</span><span style="width:170px">{"".join(f'<span class="tag" style="background:rgba(245,181,68,.12);color:var(--warn)">{x}</span>' for x in iss)}</span>
        <span style="width:80px"><span class="tag live">● Active</span></span><span style="width:20px">{ic("more",18,"var(--t3)")}</span></div>''' for i,(k,t,a,g,iss) in enumerate(data))
    main = f'''<div class="row" style="gap:12px"><div class="col" style="gap:4px"><span class="ah1">Catalog health</span><span class="abody t3">125 issues across 324 songs · checked live against Neon</span></div><div class="grow"></div>
        <div class="row search" style="width:280px;font-size:14px"><span class="grow">Search songs…</span>{ic("search",16,"var(--t1)")}</div></div>
      <div class="row" style="gap:16px">{stat("Healthy songs","199","61% of catalog","ok")}{stat("No audio features","124","ranker falls back to genre")}{stat("Missing genre","1","Get Up Jawani")}{stat("Canvas coverage","270","83% have a loop")}</div>
      <div class="row" style="gap:8px">{chips}<div class="grow"></div><span class="tag">Match: any issue ▾</span></div>
      <div class="row" style="gap:12px;padding:10px 14px;border-radius:12px;background:var(--elev)"><span class="abody grow">3 selected</span><span class="row btn" style="background:none;border:1px solid var(--b2);color:var(--t1)">{ic("repeat",15,"var(--t1)")}Retry failed jobs</span><span class="row btn">{ic("upload",15,"var(--on)")}Re-index in Algolia + Recombee</span></div>
      <div class="panel col grow" style="padding:4px 8px;min-height:0;overflow:hidden">{thead([("",18),("Song",None),("Genre",170),("Issues",170),("Status",80),("",20)])}{rows}</div>'''
    return admin('Catalog health', main)

screens = {
 'web-home': (web_home(),1440,900), 'web-home-scrolled': (web_home_scrolled(),1440,900), 'web-artist': (web_artist(),1440,900),
 'web-playlist': (web_playlist(),1440,900), 'web-now-playing': (web_now(),1440,900),
 'admin-dashboard': (admin_dash(),1440,900), 'admin-songs': (admin_songs(),1440,900),
 'web-search': (web_search(),1440,900), 'web-library': (web_library(),1440,900), 'web-shorts': (web_shorts(),1440,900), 'web-liked': (web_liked(),1440,900),
 'admin-jobs': (admin_jobs(),1440,900), 'admin-artists': (admin_artists(),1440,900), 'admin-playlists': (admin_playlists(),1440,900),
 'admin-shorts': (admin_shorts(),1440,900), 'admin-users': (admin_users(),1440,900), 'admin-health': (admin_health(),1440,900),
}
for name,_,fn in MOBILE:
    screens[name] = (f'<div style="padding:24px">{fn()}</div>', 438, 892)
labels = ''.join(f'<div class="col" style="gap:18px;align-items:center">{fn()}<span class="h3 t2">{lab}</span></div>' for _,lab,fn in MOBILE)
screens['mobile-all'] = (f'<div class="board">{labels}</div>', 64*2+390*len(MOBILE)+56*(len(MOBILE)-1), 56*2+844+18+24)

for name,(body,w,h) in screens.items():
    (OUT/f'{name}.html').write_text(page(name, body, w, h))
print('\n'.join(f'{n} {w}x{h}' for n,(_,w,h) in screens.items()))
