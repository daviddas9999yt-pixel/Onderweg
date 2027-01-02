"""Maakt elke week een nieuw landschap en een nieuwe verrassing voor Onderweg.

Draait in GitHub Actions. Vraagt Gemini om een plaatje in de stijl van de
voorbeelden in generator/ref, knipt het uit (zwarte lucht wordt doorzichtig),
controleert het en zet het in extra/ met een regel in extra/manifest.json.
De app haalt dat manifest op; opnieuw bouwen is niet nodig.
"""
import base64, io, json, os, random, sys, time, datetime
import numpy as np, requests
from PIL import Image
from scipy import ndimage
from scipy.ndimage import median_filter

KEY = os.environ.get("GEMINI_API_KEY", "").strip()
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
EXTRA = os.path.join(ROOT, "extra")
REF = os.path.join(ROOT, "generator", "ref")
API = "https://generativelanguage.googleapis.com/v1beta"
WAT = sys.argv[1] if len(sys.argv) > 1 else "alles"   # alles | landschap | verrassing

STIJL = ("Use the attached image only as the exact style reference: same painterly brush style, same deep navy-blue "
         "palette, subtle copper-orange rim light only on the top edges, calm, minimal, little detail. "
         "Pure solid black background / sky. No text, no logo, no watermark, no frame.")

LANDSCHAPPEN = [
    "misty karst mountains of Guilin, China, with a calm river", "red desert of central Australia with a distant Uluru",
    "Swiss Alps with soft green valleys and far snowy peaks", "Icelandic lava plains with a far glacier",
    "Scottish highlands with a quiet loch", "Norwegian fjord with steep calm cliffs", "Tuscan rolling hills with cypress rows",
    "Sahara dunes in long soft waves", "Mongolian steppe with endless grass", "Japanese rice terraces with a far volcano",
    "Canadian lakes with pine forest", "Patagonian plains with far jagged peaks", "Bolivian salt flat with far volcanoes",
    "Dutch dunes along the North Sea", "Frisian wadden mudflats at low tide", "Andes altiplano with a far snow volcano",
    "African savanna with lone acacia trees", "Lapland snowy taiga", "Provence lavender fields with far hills",
    "Irish green cliffs above a calm sea", "Grand Canyon plateau", "Himalaya foothills with far giant peaks",
    "Paris seen from very far away, a tiny Eiffel tower on the horizon over fields", "Amsterdam far on the horizon, a few tiny towers over the polder",
    "New Zealand volcanic plateau", "Colombian coffee hills with palm trees", "Moroccan Atlas mountains", "Faroe Islands green slopes",
]
BIJZONDER = [
    "the pyramids of Giza far on the horizon over calm desert dunes",
    "a volcano erupting far away, glowing orange lava and a soft plume of smoke, over dark plains",
    "Machu Picchu on its green mountain ridge above the clouds",
    "Uluru, the great red rock, alone on a wide flat plain",
    "Stonehenge on a quiet grassy plain",
    "Angkor Wat temple towers far away above a calm forest",
    "the Great Wall of China winding over soft hills",
    "a lighthouse on a rocky coast with calm sea",
    "Mont Saint-Michel far away on the flat tidal sand",
    "Easter Island moai statues on a grassy hill by the sea",
    "a geyser erupting in Iceland, steam over a dark plain",
    "the Taj Mahal far away over calm gardens and water",
    "Petra-like rose rock cliffs in a quiet desert valley",
    "Cappadocia fairy chimneys with a few hot air balloons far away",
]
BERGEN = [
    "majestic snow-capped Alps peaks like the Matterhorn far away, above soft valleys",
    "Torres del Paine granite towers with snow, Patagonia, above a calm plain",
    "Himalaya with giant snowy peaks like Everest far on the horizon",
    "Canadian Rockies with snowy peaks and a turquoise lake",
    "Dolomites with pale snowy rock towers above green slopes",
    "Andes with a perfect snow volcano like Cotopaxi over the altiplano",
    "Mount Fuji, snowy cone, far over quiet hills",
    "Norwegian snowy mountains around a calm fjord",
    "Alaska wide snowy mountain range above a river valley",
    "Kilimanjaro with snowy top far over the savanna",
    "Pyrenees with snowy ridges in soft evening light",
    "New Zealand Southern Alps with snowy peaks above a lake",
    "Karakoram snowy giant peaks like K2, far and calm",
    "Tatra mountains with snowy ridges above pine forest",
]
VOGELS = ["flamingo", "Andean condor", "albatross", "pelican", "grey heron", "white stork", "barn swallow", "red kite",
          "hummingbird", "scarlet macaw", "snowy owl", "bald eagle", "common crane", "spoonbill", "golden eagle", "puffin",
          "kingfisher", "toucan", "osprey", "great egret"]
DINGEN = ["a large kite with a long tail", "a paraglider", "a glowing paper sky lantern", "a small vintage biplane",
          "a flying whale, gentle and dreamlike", "a manta ray gliding through the air, dreamlike", "a sailing ship floating on a cloud",
          "a dandelion seed drifting, large and luminous", "a hang glider", "a tiny floating island with one tree",
          "a hot air balloon shaped like a fish", "a glider plane", "a flock of glowing fireflies forming a spiral",
          "a flying carpet", "a paper airplane, large", "a small comet with a soft tail", "a dragonfly, large and delicate",
          "a winged seed of a maple tree, large, spinning", "a feather drifting slowly", "a weather balloon"]


def models():
    r = requests.get(f"{API}/models", params={"key": KEY, "pageSize": 200}, timeout=60)
    r.raise_for_status()
    ns = [m["name"] for m in r.json().get("models", []) if "generateContent" in m.get("supportedGenerationMethods", [])]
    img = [n for n in ns if "image" in n and "imagen" not in n]
    voorkeur = ["models/gemini-3.1-flash-image", "models/gemini-2.5-flash-image"]
    img = [n for n in voorkeur if n in img] + sorted([n for n in img if n not in voorkeur], key=lambda n: ("flash" not in n, "preview" in n))
    print("beeldmodellen:", img)
    return img or ["models/gemini-3.1-flash-image", "models/gemini-2.5-flash-image"]


def vraag(model, prompt, ref, ratio):
    b64 = base64.b64encode(open(os.path.join(REF, ref), "rb").read()).decode()
    body = {"contents": [{"parts": [{"text": prompt}, {"inline_data": {"mime_type": "image/jpeg", "data": b64}}]}],
            "generationConfig": {"responseModalities": ["IMAGE"], "imageConfig": {"aspectRatio": ratio}}}
    for poging in range(2):
        r = requests.post(f"{API}/{model}:generateContent", params={"key": KEY}, json=body, timeout=240)
        if r.status_code == 400 and poging == 0:      # beeldverhouding niet ondersteund: zonder proberen
            body["generationConfig"].pop("imageConfig", None); continue
        r.raise_for_status(); break
    for c in r.json().get("candidates", []):
        for p in c.get("content", {}).get("parts", []):
            d = p.get("inlineData") or p.get("inline_data")
            if d and d.get("data"):
                return Image.open(io.BytesIO(base64.b64decode(d["data"]))).convert("RGB")
    raise RuntimeError("geen plaatje in antwoord")


def rgba(c, a):
    C = np.clip(c / np.maximum(a[..., None], 1e-3), 0, 255) * .82
    return Image.fromarray(np.dstack([C, a * 255]).astype(np.uint8), "RGBA")


def landschap(im):
    im = np.asarray(im, np.float32); H, W, _ = im.shape
    if W > 1600:
        im = np.asarray(Image.fromarray(im.astype(np.uint8)).resize((1600, int(H * 1600 / W)), Image.LANCZOS), np.float32); H, W, _ = im.shape
    mx = im.max(2)
    if mx[: int(H * .25)].mean() > 14: raise ValueError("lucht niet zwart genoeg")
    first = np.array([np.argmax(mx[:, x] > 14) if (mx[:, x] > 14).any() else H for x in range(W)], np.float32)
    hor = np.maximum(median_filter(first, size=81, mode="wrap"), first)
    hm = float(np.median(hor))
    if not (.25 * H < hm < .8 * H): raise ValueError(f"horizon op rare hoogte {hm / H:.2f}")
    if (mx[int(H * .9):] > 10).mean() < .7: raise ValueError("onderkant niet gevuld")
    yy = np.arange(H)[:, None]
    a = np.maximum(np.clip((mx - 4) / 14, 0, 1), np.clip((yy - (hor[None, :] + 3)) / 3, 0, 1))
    B = 220; n = W - B; w = np.linspace(0, 1, B)[None, :, None]
    ra = np.dstack([im * a[..., None], a[..., None]])
    o = ra[:, :n].copy(); o[:, :B] = ra[:, n:n + B] * (1 - w) + ra[:, :B] * w
    A = o[..., 3]; C = o[..., :3] / np.maximum(A[..., None], 1e-3)
    rows = np.where(A.max(1) > .02)[0]; y0 = max(int(rows[0]) - 4, 0)
    img = Image.fromarray(np.dstack([np.clip(C[y0:], 0, 255) * .82, A[y0:] * 255]).astype(np.uint8), "RGBA")
    prof = [round(float(v - y0), 1) for v in hor[:n][::4]]
    return img, {"w": n, "h": int(H - y0), "p": prof, "hm": round(hm - y0, 1)}


def stuk(c, lm):
    m = c.max(2); a = np.clip((m - 8) / 22, 0, 1) * lm
    return a


def vogel(im):
    im = np.asarray(im, np.float32); mx = im.max(2)
    lab, n = ndimage.label(ndimage.binary_dilation(mx > 20, iterations=5))
    objs = [(i + 1, o) for i, o in enumerate(ndimage.find_objects(lab))]
    objs = sorted(objs, key=lambda t: -(lab[t[1]] == t[0]).sum())[:3]
    if len(objs) < 3: raise ValueError("geen drie standen gevonden")
    objs.sort(key=lambda t: t[1][1].start)
    sz = [(lab == l).sum() for l, _ in objs]
    if max(sz) > 2.6 * min(sz): raise ValueError("standen te verschillend van grootte")
    beaks = []
    for l, o in objs:
        sub = (lab[o] == l) & (mx[o] > 40); ys, xs = np.where(sub); i = np.argmax(xs)
        beaks.append((o[1].start + xs[i], o[0].start + ys[i]))
    # één vak dat alle drie de standen omvat, gemeten vanaf de snavel
    L = max(bx - o[1].start for (bx, _), (_, o) in zip(beaks, objs)) + 6
    R = max(o[1].stop - bx for (bx, _), (_, o) in zip(beaks, objs)) + 6
    U = max(by - o[0].start for (_, by), (_, o) in zip(beaks, objs)) + 6
    D = max(o[0].stop - by for (_, by), (_, o) in zip(beaks, objs)) + 6
    H, W = mx.shape; P = np.zeros((H + 2 * 600, W + 2 * 600, 3), np.float32); P[600:600 + H, 600:600 + W] = im
    LP = np.zeros((H + 1200, W + 1200), np.int32); LP[600:600 + H, 600:600 + W] = lab
    frames = []
    for (bx, by), (l, o) in zip(beaks, objs):
        x0, y0 = bx - L + 600, by - U + 600
        c = P[y0:y0 + U + D, x0:x0 + L + R]; lm = LP[y0:y0 + U + D, x0:x0 + L + R] == l
        frames.append(rgba(c, stuk(c, lm)))
    return frames, {"ax": int(L), "ay": int(U)}


def ding(im):
    im = np.asarray(im, np.float32); mx = im.max(2)
    lab, n = ndimage.label(ndimage.binary_dilation(mx > 16, iterations=8))
    if n == 0: raise ValueError("leeg plaatje")
    sizes = ndimage.sum(np.ones_like(mx), lab, range(1, n + 1)); l = int(np.argmax(sizes)) + 1
    o = ndimage.find_objects(lab)[l - 1]
    y0, y1, x0, x1 = max(o[0].start - 6, 0), o[0].stop + 6, max(o[1].start - 6, 0), o[1].stop + 6
    c = im[y0:y1, x0:x1]
    if (y1 - y0) * (x1 - x0) > .6 * mx.size: raise ValueError("ding vult het hele beeld")
    return rgba(c, stuk(c, lab[y0:y1, x0:x1] == l)), {}


def klein(img, maxw):
    if img.width > maxw: img = img.resize((maxw, round(img.height * maxw / img.width)), Image.LANCZOS)
    return img


def main():
    if not KEY: sys.exit("GEMINI_API_KEY ontbreekt")
    man = json.load(open(os.path.join(EXTRA, "manifest.json")))
    rnd = random.Random()
    vandaag = datetime.date.today()
    # eerste week: elke dag iets nieuws, daarna alleen op maandag
    if not os.environ.get("HANDMATIG") and vandaag > datetime.date(2027, 1, 6) and vandaag.weekday() != 0:
        print("vandaag niets nieuws (alleen op maandag)"); return
    week = vandaag.strftime("%Y-%m-%d") + ("-" + str(int(time.time()) % 10000) if os.environ.get("HANDMATIG") else "")
    ms = models(); gedaan = []
    gebruikt = {x.get("thema") for x in man["landschappen"] + man["verrassingen"]}

    def probeer(fn, prompt, ref, ratio):
        fout = None
        for m in ms[:3]:
            for poging in range(3):
                try:
                    return fn(vraag(m, prompt, ref, ratio))
                except Exception as e:
                    fout = e; print(f"  {m} poging {poging + 1}: {e}")
        raise RuntimeError(f"mislukt: {fout}")

    if WAT in ("alles", "landschap"):
        r = rnd.random()   # bergen met sneeuw, een bijzondere plek, of een ander mooi landschap
        lijst = BERGEN if r < .4 else BIJZONDER if r < .7 else LANDSCHAPPEN
        thema = rnd.choice([t for t in lijst if t not in gebruikt] or lijst)
        print("landschap:", thema)
        prompt = (f"{STIJL} A wide panoramic landscape: {thema}. The landscape fills only the lower half; the upper half is pure black. "
                  "Calm and sparse, far horizon, nothing large in the foreground. The left and right edges must continue naturally so the image can repeat seamlessly.")
        img, meta = probeer(landschap, prompt, "landschap.jpg", "21:9")
        f = f"land_{week}.webp"; img.save(os.path.join(EXTRA, f), "WEBP", quality=84, method=6)
        man["landschappen"].append({"id": week, "thema": thema, "img": "extra/" + f, **meta}); gedaan.append(thema)

    if WAT in ("alles", "verrassing"):
        isvogel = rnd.random() < .55
        lijst = VOGELS if isvogel else DINGEN
        thema = rnd.choice([t for t in lijst if t not in gebruikt] or lijst)
        print("verrassing:", thema)
        if isvogel:
            prompt = (f"{STIJL}"" Paint the creature or object in its real, rich natural colors, warmly lit by golden sunlight, clearly brighter and more colorful than the navy landscape, not blue-grey." f" One image showing three animation frames of the exact same individual {thema} in flight, identical species, colors, markings and size in every frame, side by side in one horizontal row with lots of space between them, "
                      "all exactly the same size, all facing right, exact side view: first wings fully up, second wings level and spread, third wings fully down. "
                      "Nothing else in the image.")
            frames, meta = probeer(vogel, prompt, "vogels.jpg", "16:9")
            fs = []
            for k, fr in enumerate(frames):
                fn = f"vogel_{week}_{k}.webp"; fr.save(os.path.join(EXTRA, fn), "WEBP", quality=88); fs.append("extra/" + fn)
            item = {"id": "v" + week, "soort": "vogel", "thema": thema, "frames": fs, **meta}
        else:
            prompt = (f"{STIJL}"" Paint the creature or object in its real, rich natural colors, warmly lit by golden sunlight, clearly brighter and more colorful than the navy landscape, not blue-grey." f" One single {thema}, seen from the side, moving to the right, small and centered with lots of empty black space around it. Nothing else in the image.")
            img, meta = probeer(ding, prompt, "dingen.jpg", "16:9")
            img = klein(img, 420); fn = f"ding_{week}.webp"; img.save(os.path.join(EXTRA, fn), "WEBP", quality=88)
            item = {"id": "d" + week, "soort": "ding", "thema": thema, "img": "extra/" + fn}
        nacht = any(w in thema for w in ("owl", "lantern", "firefl", "comet", "glowing", "luminous"))
        item["wanneer"] = "nacht" if nacht else "dag"
        man["verrassingen"].append(item); gedaan.append(thema)

    json.dump(man, open(os.path.join(EXTRA, "manifest.json"), "w"), ensure_ascii=False, indent=1)
    print("klaar:", gedaan)


if __name__ == "__main__":
    main()
