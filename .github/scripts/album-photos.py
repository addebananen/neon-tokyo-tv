"""Pictures for the album's walk (os-4k-o.sh): free ones from Pexels, fetched as it runs, never kept in
the repo. Each is made what a phone would send: its own size (some too small for the screen), a day it
was taken, and every sixth lying on its side with only the EXIF to say so.
  python3 album-photos.py <folder> [how many]"""
import concurrent.futures, datetime, io, os, sys, urllib.request
from PIL import Image, ImageOps

IDS = ("1123199 11665168 13436079:1600x1200 14131034:1920x1080 14140163 1510610 18257204 18867525:3000x1688 "
       "20880448:1200x1800 27278689:3500x1969 2816903 30307073 3048538:3000x1561 31118383:3024x3780 31667360 "
       "32012810 34411249 3532924 36835756 4621374 4763005 5018989 5019002:1080x1920 5276057 6288743 6305645 "
       "6530615 6555016 6955659 7328324 7328327:1920x1280 8043181:3024x3024").split()

# A life in it, as an album has: these very days in other years (years ago, days off), one summer, one week in a city
DAYS = {28: (5, 0), 3: (3, 1), 16: (3, 1), 26: (3, 2), 24: (2, -1), 27: (2, -1), 29: (2, 0), 25: (1, 0), 21: (1, 0), 22: (1, 1)}
SUMMER = (0, 1, 2, 4, 6, 8, 9, 15, 19, 20, 23, 31)
CITY = (5, 7, 10, 12, 13, 14, 17, 18)


def one(at):
    k, (name, _, size) = at, IDS[at].partition(":")
    url = f"https://images.pexels.com/photos/{name}/pexels-photo-{name}.jpeg?auto=compress&cs=srgb&w=4032&h=4032&fit=max"
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        im = ImageOps.exif_transpose(Image.open(io.BytesIO(urllib.request.urlopen(req, timeout=40).read()))).convert("RGB")
    except Exception as e:
        print(f"::warning::{name}: {e}")
        return None
    if size:
        im = ImageOps.fit(im, tuple(int(v) for v in size.split("x")), Image.LANCZOS)
    else:
        im.thumbnail((4032, 4032), Image.LANCZOS)
    day = datetime.datetime(2023 + k % 3, 1 + (k * 5) % 12, 1 + (k * 7) % 27, 9 + k % 11, (k * 13) % 60)
    if k in SUMMER:
        day = datetime.datetime(2024, 6 + k % 3, 1 + (k * 7) % 27, 9 + k % 11, (k * 13) % 60)
    if k in CITY:
        day = datetime.datetime(2025, 4, 8 + k % 6, 18 + k % 5, (k * 13) % 60)
    # (some of these very days in earlier years, for On This Day)
    if k in DAYS:
        ago, off = DAYS[k]
        day = (datetime.datetime.now() + datetime.timedelta(days=off)).replace(hour=9 + k % 11)
        day -= datetime.timedelta(days=round(365.25 * ago))
    ex = Image.Exif()
    ex[306] = day.strftime("%Y:%m:%d %H:%M:%S")
    ex[0x8769] = {0x9003: ex[306]}
    shown = im.size
    if k % 6 == 2:
        im = im.rotate(90, expand=True)
        ex[0x112] = 6
    im.save(os.path.join(sys.argv[1], f"{k:02d}-{name}.jpg"), quality=90, exif=ex)
    return f"{name} {shown[0]}x{shown[1]}"


os.makedirs(sys.argv[1], exist_ok=True)
most = int(sys.argv[2]) if len(sys.argv) > 2 else len(IDS)
with concurrent.futures.ThreadPoolExecutor(6) as pool:
    print("\n".join(x for x in pool.map(one, range(min(most, len(IDS)))) if x))
