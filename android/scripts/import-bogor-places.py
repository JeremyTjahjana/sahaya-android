"""Build the pilot asset from Overture GeoJSONSeq, the OSM city boundary and OpenFreeMap z14 tiles.

Dependencies: shapely, mapbox-vector-tile. See README for the input snapshots.
"""
import argparse
from collections import Counter, defaultdict
import gzip
import json
import math
from pathlib import Path
import re
import unicodedata

import mapbox_vector_tile
from shapely.geometry import Point, shape
from shapely.prepared import prep

FOOD = {"restaurant", "casual_eatery", "cafe", "coffee_shop", "fast_food", "food_court"}
SHOP = {"food_and_beverage_store", "convenience_store", "supermarket", "grocery_store",
        "greengrocer", "bakery", "general", "kiosk", "deli", "butcher", "seafood"}
DISTRICTS = {"Bogor Barat", "Bogor Selatan", "Bogor Tengah", "Bogor Timur", "Bogor Utara", "Tanah Sareal"}


def geojsonseq(path):
    with path.open() as stream:
        for line in stream:
            if line.strip():
                yield json.loads(line.lstrip("\x1e"))


def name_key(name):
    return re.sub(r"[^\w]+", " ", unicodedata.normalize("NFKC", name).casefold()).strip()


def meters(a, b):
    return 111_195 * math.hypot(a["lat"] - b["lat"], (a["lon"] - b["lon"]) * 0.9934)


def main(root, output):
    city_feature, = json.loads((root / "nominatim.json").read_text())["features"]
    assert city_feature["properties"]["osm_id"] == 14745927
    city = prep(shape(city_feature["geometry"]))
    districts = {}
    for feature in geojsonseq(root / "divisions.jsonl"):
        props = feature["properties"]
        name = (props.get("names") or {}).get("primary")
        if name in DISTRICTS and props.get("subtype") == "localadmin":
            districts[name] = prep(shape(feature["geometry"]))
    assert set(districts) == DISTRICTS

    # ODbL tiles have buffered features, so retain one copy per source feature ID.
    osm = {}
    for path in sorted((root / "tiles").glob("*.pbf")):
        tile_x, tile_y = map(int, path.stem.split("-"))
        data = path.read_bytes()
        tile = mapbox_vector_tile.decode(gzip.decompress(data) if data.startswith(b"\x1f\x8b") else data)
        layer = tile.get("poi", {})
        for feature in layer.get("features", []):
            p = feature["properties"]
            name = p.get("name", "").strip()
            tags = {p.get("class"), p.get("subclass")}
            category = "Toilet" if "toilets" in tags else "Food" if tags & FOOD else "Shop" if tags & SHOP else None
            if category == "Toilet" and not name:
                name = "Toilet terpetakan"
            fid = feature["id"]
            if not name or not category or not fid:
                continue
            x, y = feature["geometry"]["coordinates"]
            extent = layer["extent"]
            lon = (tile_x + x / extent) / 16384 * 360 - 180
            lat = math.degrees(math.atan(math.sinh(math.pi * (1 - 2 * (tile_y + 1 - y / extent) / 16384))))
            if city.covers(Point(lon, lat)):
                key = f"osm-openmaptiles:{fid}"
                osm.setdefault(key, {"id": key, "name": name, "category": category,
                                    "lat": round(lat, 6), "lon": round(lon, 6), "sources": [key]})
    assert osm, "No OSM points were decoded"

    overture = []
    rejected_addresses = []
    for feature in geojsonseq(root / "overture.jsonl"):
        p = feature["properties"]
        name = ((p.get("names") or {}).get("primary") or "").strip()
        tags = set((p.get("taxonomy") or {}).get("hierarchy") or ()) | {p.get("basic_category")}
        category = "Food" if tags & FOOD else "Shop" if tags & SHOP else None
        licenses = {s.get("license") for s in p.get("sources") or []}
        if not name or not category or (p.get("confidence") or 0) < 0.6:
            continue
        if not licenses or not licenses <= {"CDLA-Permissive-2.0", "CC0-1.0"}:
            continue
        lon, lat = feature["geometry"]["coordinates"]
        if not city.covers(Point(lon, lat)):
            continue
        key = "overture:" + feature["id"]
        place = {"id": key, "name": name, "category": category, "lat": round(lat, 6), "lon": round(lon, 6), "sources": [key]}
        addresses = [a.get("freeform") for a in p.get("addresses") or []]
        address = next((a.strip() for a in addresses if a and a.strip()), None)
        if address:
            normalized = re.sub(r"\bbogor bar\b", "bogor barat", name_key(address))
            normalized = normalized.replace("tanah sereal", "tanah sareal")
            declared = {district for district in districts if district.casefold() in normalized}
            if (declared and not any(districts[district].covers(Point(lon, lat)) for district in declared)
                    or name_key(name) == "soto mie agih bogor" and "313" in address):
                rejected_addresses.append((name, sorted(declared)))
            else:
                address = re.split(r"\b(?:phone|telepon|telp)\b", address, maxsplit=1, flags=re.I)[0].strip(' ",')
                if address:
                    place["address"] = address
        overture.append((p["confidence"], place))
    assert overture, "No Overture points passed the filters"

    by_name = defaultdict(list)
    removed = Counter()
    for place in list(osm.values()) + [p for _, p in sorted(overture, key=lambda pair: (-pair[0], pair[1]["id"]))]:
        # A city suffix is often an alias. A match still needs close coordinates.
        # Several toilets at one site may share a name but have separate entrances.
        normalized_name = place["id"] if place["category"] == "Toilet" else name_key(place["name"]).removesuffix(" bogor")
        bucket = by_name[(place["category"], normalized_name)]
        match = min(bucket, key=lambda other: meters(place, other), default=None)
        if match is not None and meters(place, match) <= 30:
            removed[place["id"].split(":")[0]] += 1
            match["sources"].extend(place["sources"])
            if "address" not in match and "address" in place:
                match["address"] = place["address"]
        else:
            bucket.append(place)
    places = sorted((p for group in by_name.values() for p in group), key=lambda p: p["id"])
    output.write_text("[\n" + ",\n".join(json.dumps(p, ensure_ascii=False, separators=(",", ":")) for p in places) + "\n]\n")
    print("Inputs", len(osm), "OSM,", len(overture), "Overture")
    print("Duplicates merged", dict(removed))
    print("Counts", dict(Counter(p["category"] for p in places)))
    print("Conflicting addresses omitted", len(rejected_addresses), rejected_addresses[:12])
    for name, area in sorted(districts.items()):
        rows = [p for p in places if area.covers(Point(p["lon"], p["lat"]))]
        # Inspect three food venues and two shops, preferring cross-source records.
        sample = []
        for category, limit in (("Food", 3), ("Shop", 2)):
            options = sorted((p for p in rows if p["category"] == category),
                             key=lambda p: (not (len({s.split(":")[0] for s in p["sources"]}) > 1),
                                            "address" not in p, p["id"]))
            sample.extend(options[:limit])
        print(name, dict(Counter(p["category"] for p in rows)), *[
            (p["name"], p["category"], p["lat"], p["lon"], p.get("address"), p["sources"]) for p in sample
        ], sep="\n  ")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input_directory", type=Path)
    parser.add_argument("output_asset", type=Path)
    args = parser.parse_args()
    main(args.input_directory, args.output_asset)
