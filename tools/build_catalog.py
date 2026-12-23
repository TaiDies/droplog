"""Builds assets/droplog/catalog.json from public SkyBlock data.

usage: python -I build_catalog.py <data dir> <output json>

<data dir> holds:
  sheet/tracker.csv  the "Tracker" tab of v1dd's RNG DROP TRACKER spreadsheet, as CSV
  api/items.json     https://api.hypixel.net/v2/resources/skyblock/items
  neu/               a clone of NotEnoughUpdates/NotEnoughUpdates-REPO (MIT)
  skyhanni/          a clone of SkyHanniStudios/SkyHanni-REPO (MIT)
"""
import base64
import csv
import glob
import json
import os
import re
import sys

DATA, OUT = sys.argv[1], sys.argv[2]

ROMAN = ["", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"]
TIER_COLOR = {
    "COMMON": "f", "UNCOMMON": "a", "RARE": "9", "EPIC": "5", "LEGENDARY": "6",
    "MYTHIC": "d", "DIVINE": "b", "SPECIAL": "c", "VERY_SPECIAL": "c",
}
# Vanilla items the NEU repo stores with a 1.8 id and no modern model.
LEGACY = {
    "minecraft:skull": "player_head", "minecraft:dye": "ink_sac", "minecraft:fish": "cod",
    "minecraft:record_13": "music_disc_13", "minecraft:enchanted_book": "enchanted_book",
    "minecraft:yellow_flower": "dandelion", "minecraft:deadbush": "dead_bush",
}


def load(path):
    with open(os.path.join(DATA, path), encoding="utf-8") as handle:
        return json.load(handle)


def strip(text):
    # drops colour codes and the private-use glyphs of Hypixel's resource pack
    return re.sub("§.|[\ue000-\uf8ff]", "", text or "").strip()


BOOK_LINE = re.compile(r".+ (I|II|III|IV|V|VI|VII|VIII|IX|X)$")


def book_line(entry):
    lines = [line for line in entry.get("lore", []) if strip(line)]
    for line in lines:
        if BOOK_LINE.match(strip(line)):
            return line
    return next((line for line in lines if strip(line) != "Combinable in Anvil"), None)


def norm(text):
    text = strip(text).lower().replace("’", "'")
    text = re.sub(r"[◆✿⚚✦➊]", "", text)
    return re.sub(r"\s+", " ", text).strip()


# ---------------------------------------------------------------- item index
api = {item["id"]: item for item in load("api/items.json")["items"]}

neu = {}
for path in glob.glob(os.path.join(DATA, "neu/items/*.json")):
    try:
        with open(path, encoding="utf-8") as handle:
            entry = json.load(handle)
    except (OSError, ValueError):
        continue
    neu[entry.get("internalname") or os.path.basename(path)[:-5]] = entry

PET_IDS = {
    key for key, entry in neu.items()
    if ";" in key and "petInfo" in entry.get("nbttag", "")
}


def canonical(item_id):
    """One id for every tier of a pet or rune; everything else unchanged."""
    if item_id in PET_IDS:
        return "PET_" + item_id.split(";")[0]
    base = item_id.split(";")[0]
    if base.endswith("_RUNE"):
        return base
    return item_id


def api_id(item_id):
    return item_id.replace("-", ":")


def neu_name(item_id):
    entry = neu.get(item_id)
    if not entry:
        return None
    name = strip(entry.get("displayname", ""))
    if item_id in PET_IDS:
        return re.sub(r"^\[Lvl [^\]]*\]\s*", "", name)
    if name == "Enchanted Book" and book_line(entry):
        return strip(book_line(entry))
    if item_id.split(";")[0].endswith("_RUNE"):
        return re.sub(r"\s+(I|II|III)$", "", name.replace("◆", "").strip())
    if item_id.startswith("ATTRIBUTE_SHARD_"):
        for line in entry.get("lore", []):
            found = re.match(r"(.+?)\s+I+$", strip(line))
            if found:
                return found.group(1) + " Shard"
    return name


def neu_color(item_id):
    entry = neu.get(item_id)
    if not entry:
        return None
    name = entry.get("displayname", "")
    if item_id in PET_IDS:
        name = name.split("]", 1)[-1]
    if strip(name) == "Enchanted Book" and book_line(entry):
        name = book_line(entry)
    codes = re.findall("§([0-9a-f])", name)
    return codes[0] if codes else None


def skull_from_nbt(nbt):
    found = re.search(r'textures:\[(?:0:)?\{(?:[^}]*?)Value:"([^"]+)"', nbt)
    return found.group(1) if found else None


def icon_for(item_id):
    icon = {}
    entry = neu.get(item_id)
    info = api.get(api_id(item_id))
    if entry:
        nbt = entry.get("nbttag", "")
        model = re.search(r'ItemModel:"([^"]+)"', nbt)
        if model:
            icon["model"] = model.group(1).replace("minecraft:", "")
        else:
            legacy = entry.get("itemid", "")
            icon["model"] = LEGACY.get(legacy, legacy.replace("minecraft:", ""))
        skull = skull_from_nbt(nbt)
        if skull:
            icon["model"] = "player_head"
            icon["skull"] = skull
        color = re.search(r"display:\{[^}]*?color:(\d+)", nbt)
        if color:
            icon["dye"] = int(color.group(1))
        if "ench:" in nbt:
            icon["glint"] = True
    if info:
        if info.get("skin"):
            icon["model"] = "player_head"
            icon["skull"] = info["skin"]["value"]
        elif "model" not in icon:
            icon["model"] = info.get("material", "PAPER").lower()
        if info.get("item_model", "").startswith("hypixel_skyblock:"):
            icon["pack"] = info["item_model"]
        if info.get("glowing"):
            icon["glint"] = True
        if info.get("color") and "dye" not in icon:
            red, green, blue = (int(part) for part in info["color"].split(","))
            icon["dye"] = red << 16 | green << 8 | blue
    # items drawn by Hypixel's own resource pack need a vanilla stand-in without it
    if icon.get("model", "").startswith("hypixel_skyblock:"):
        icon["pack"] = icon.pop("model")
        legacy = entry.get("itemid", "") if entry else ""
        icon["model"] = LEGACY.get(legacy, legacy.replace("minecraft:", ""))
        if not icon["model"] and info:
            icon["model"] = info.get("material", "PAPER").lower()
    icon["model"] = {"yellow_flower": "dandelion", "deadbush": "dead_bush"}.get(icon.get("model"), icon.get("model")) or "paper"
    return icon


def title(item_id):
    base, _, level = item_id.partition(";")
    words = base.replace("ULTIMATE_", "").replace("_", " ").title()
    if level.isdigit() and not base.endswith("_RUNE") and int(level) < len(ROMAN):
        words += " " + ROMAN[int(level)]
    return words


def pet_variants(pet):
    base = pet[4:]
    return sorted((key for key in PET_IDS if key.split(";")[0] == base),
                  key=lambda key: int(key.split(";")[1]))


items = {}


def register(item_id):
    """Adds the item behind a raw id to the catalog and returns its catalog id."""
    key = canonical(item_id)
    if key in items:
        return key
    source = item_id
    if key.startswith("PET_") and pet_variants(key):
        source = pet_variants(key)[-1]
    elif key.endswith("_RUNE") and source not in neu:
        source = key + ";1"
    info = api.get(api_id(source))
    name = neu_name(source) or (strip(info["name"]) if info else None) or title(key)
    if key.startswith("PET_"):
        name += " Pet"
    color = neu_color(source) or TIER_COLOR.get((info or {}).get("tier"), "f")
    items[key] = {"name": name, "color": color, "icon": icon_for(source)}
    return key


# ------------------------------------------------------------- name matching
by_name = {}


def index(name, item_id):
    by_name.setdefault(norm(name), item_id)


for item_id, info in api.items():
    index(info["name"], item_id.replace(":", "-"))
for item_id in sorted(neu):
    if re.search(r"_(MINIBOSS|MONSTER|NPC|BOSS|SC|ANIMAL)$", item_id):
        continue
    name = neu_name(item_id)
    if not name:
        continue
    index(name, item_id)
    if item_id in PET_IDS:
        index(name + " Pet", item_id)

ARABIC = {str(number): ROMAN[number] for number in range(1, 11)}

# Spreadsheet wording that does not match the in-game item name.
ALIASES = {
    "duplex 1": ["ULTIMATE_REITERATE;1"],
    "high class archfiend dice": ["HIGH_CLASS_ARCHFIEND_DICE"],
    "any tier 6 book": ["SHARPNESS;6", "PROTECTION;6", "GIANT_KILLER;6", "GROWTH;6", "POWER;6"],
    "any tier 7 book": ["SHARPNESS;7", "PROTECTION;7", "GIANT_KILLER;7", "GROWTH;7", "POWER;7"],
    "exceedingly rare ender artifact upgrader": ["EXCEEDINGLY_RARE_ENDER_ARTIFACT_UPGRADER"],
    "endstone idol": ["ENDSTONE_IDOL"],
    "quantum 3 book bundle": ["ENCHANTED_BOOK_BUNDLE_QUANTUM"],
    "the one book bundle": ["ENCHANTED_BOOK_BUNDLE_THE_ONE"],
    "mcgrubbers burger": ["MCGRUBBER_BURGER"],
    "recombobulator": ["RECOMBOBULATOR_3000"],
    "chain of end times": ["CHAIN_END_TIMES"],
    "flawless gemstone": ["FLAWLESS_%s_GEM" % gem for gem in (
        "RUBY", "AMBER", "AMETHYST", "JADE", "SAPPHIRE", "TOPAZ", "JASPER", "OPAL",
        "ONYX", "AQUAMARINE", "CITRINE", "PERIDOT")],
    "littlefoots fluff": ["LITTLEFOOT_FLUFF"],
    "aspect of the dragon": ["ASPECT_OF_THE_DRAGON"],
    "crown of green": ["CROWN_OF_GREED"],
    "epic combat exp boost": ["PET_ITEM_COMBAT_SKILL_BOOST_EPIC"],
    "rare combat exp boost": ["PET_ITEM_COMBAT_SKILL_BOOST_RARE"],
    "snow minion": ["SNOW_GENERATOR_1"],
}
ALIASES.update({"master skull tier %d" % n: ["MASTER_SKULL_TIER_%d" % n] for n in range(1, 6)})
RARITY_WORDS = {"common": "f", "uncommon": "a", "rare": "9", "epic": "5", "legendary": "6"}


def match(name):
    """Returns the raw ids a spreadsheet drop name stands for (may be empty)."""
    wanted = norm(name)
    if wanted in ALIASES:
        return ALIASES[wanted]
    tries = [wanted]
    bare = re.sub(r"\s*\([^)]*\)", "", wanted).strip()
    tries.append(bare)
    number = re.match(r"^(.*?)\s+(\d+)$", bare)
    roman = re.match(r"^(.*?)\s+(i|ii|iii|iv|v|vi|vii|viii|ix|x)$", bare)
    if roman:
        level = str(ROMAN.index(roman.group(2).upper()))
        number = re.match(r"^(.*?)\s+(\d+)$", roman.group(1) + " " + level)
    if number and number.group(2) in ARABIC:
        level = number.group(2)
        stem = number.group(1)
        book = stem.upper().replace(" ", "_").replace("-", "_")
        if book == "LOOTING":
            book = "LOOTING_NEW"
        for candidate in (book + ";" + level, "ULTIMATE_" + book + ";" + level):
            if candidate in neu:
                return [candidate]
        tries.append(stem + " " + ARABIC[level].lower())
    tries += [bare + " pet", re.sub(r"\s+pet$", "", bare), re.sub(r"\s+rune.*$", " rune", bare),
              bare + " rune", re.sub(r"^epic |^legendary |^rare ", "", bare)]
    for candidate in tries:
        if candidate in by_name:
            return [by_name[candidate]]
    return []


# ------------------------------------------------------------------- tracker
tracker, unmatched, seen = [], [], {}
with open(os.path.join(DATA, "sheet/tracker.csv"), encoding="utf-8") as handle:
    for row in csv.reader(handle):
        if len(row) < 5 or row[0] not in ("TRUE", "FALSE"):
            continue
        source, category, name, chance = (row[1].strip(), row[2].strip(), row[3].strip(), row[4].strip())
        note = row[5].strip() if len(row) > 5 else ""
        found = match(name)
        if not found:
            unmatched.append((category, source, name))
        key = f"{category}|{source}|{name}".lower()
        seen[key] = seen.get(key, 0) + 1
        if seen[key] > 1:
            key += f"#{seen[key]}"
        ids = list(dict.fromkeys(register(item) for item in found))
        rarity = ""
        word = norm(name).split(" ")[0]
        if word in RARITY_WORDS:
            pet = norm(name)[len(word) + 1:].upper().replace(" ", "_")
            if "PET_" + pet in items or pet_variants("PET_" + pet):
                ids = [register(pet_variants("PET_" + pet)[0])]
                rarity = RARITY_WORDS[word]
        if rarity and (category, source, name) in unmatched:
            unmatched.remove((category, source, name))
        tracker.append({
            "id": key, "rarity": rarity, "category": category, "source": source, "name": name,
            "chance": chance, "note": note,
            "items": ids,
        })

# ----------------------------------------------------------------------- log
slayer_lists = load("skyhanni/constants/SlayerProfitTrackerItems.json")["slayers"]
fishing = load("skyhanni/constants/FishingProfitItems.json")["categories"]
diana = load("skyhanni/constants/DianaDrops.json")["diana_drops"]
dragons = load("skyhanni/constants/DragonProfitTrackerItems.json")["items"]
ghosts = load("skyhanni/constants/GhostDrops.json")["ghost_drops"]
garden = load("skyhanni/constants/Garden.json")

mobs = []  # (panorama, mob name, [drop ids])
for item_id, entry in sorted(neu.items()):
    for recipe in entry.get("recipes", []):
        if recipe.get("type") != "drops":
            continue
        drops = [drop["id"].split(":")[0] for drop in recipe.get("drops", [])]
        mobs.append((recipe.get("panorama"), strip(recipe.get("name", "")), drops))

SKIP = {"SKYBLOCK_COIN", "COINS", "SKYBLOCK_BIT"}


def mob_drops(panorama=None, names=None):
    result = []
    for where, name, drops in mobs:
        if panorama is not None and where != panorama:
            continue
        if names is not None and not re.search(names, name):
            continue
        result += drops
    return result


def sheet(category=None, source=None):
    result = []
    for entry in tracker:
        if category and entry["category"] != category:
            continue
        if source and entry["source"] != source:
            continue
        result += entry["items"]
    return result


log = []


def add(tab, source, *groups):
    ids = []
    for group in groups:
        for item_id in group:
            base = item_id.split(";")[0]
            if base in SKIP or item_id in SKIP or item_id.startswith("ESSENCE_") and ";" in item_id:
                continue
            if item_id in items:
                key = item_id
            elif item_id in neu or api_id(item_id) in api:
                key = register(item_id)
            else:
                continue
            if key not in ids:
                ids.append(key)
    if ids:
        log.append({"tab": tab, "source": source, "items": ids})


for boss, drops in slayer_lists.items():
    add("Slayers", boss, sheet("Slayers", boss), drops)

floor_bosses = {
    1: r"^Bonzo", 2: r"^Scarf", 3: r"^(The Professor|Fels|Guardian)", 4: r"^Thorn",
    5: r"^Livid", 6: r"^Sadan", 7: r"^(Necron|Maxor|Storm|Goldor)",
}
for floor, pattern in floor_bosses.items():
    add("Dungeons", f"Floor {floor}", sheet("Dungeons", f"Floor {floor}"), mob_drops("dungeon", pattern))
on_floors = {item for source in log if source["tab"] == "Dungeons" for item in source["items"]}
add("Dungeons", "Catacombs", sheet("Dungeons", "Dungeons"), sheet("Dungeons", "Misc"),
    [item for item in mob_drops("dungeon") if canonical(item) not in on_floors])

add("Kuudra", "Kuudra", sheet("Kuudra"), ["KUUDRA_TEETH", "KUUDRA_MANDIBLE", "KUUDRA_KEY"])

add("Fishing", "Water", fishing["Water"], fishing["Junk"], sheet("Fishing", "Water"))
add("Fishing", "Crimson Isle", fishing["Lava"], fishing["Trophy Fish"], sheet("Fishing", "Lava"))
add("Fishing", "Crystal Hollows & Mines", fishing["Crystal Hollows"], fishing["Dwarven Mines"])
add("Fishing", "Spooky Festival", fishing["Spooky Festival"])
add("Fishing", "Fishing Festival", fishing["Fishing Festival"])
add("Fishing", "Jerry's Workshop", fishing["Winter Island"])
add("Fishing", "Backwater Bayou", fishing["Backwater Bayou"])
add("Fishing", "Moonglade Marsh", mob_drops("foraging_2", r"Sea Creature|Loch|Nessie|Hydrospear|Salmon|Cod|Seacurse|Lumisquid"))
add("Fishing", "Lotus Atoll", fishing["Lotus Atoll"], fishing["Trophy Frog"], mob_drops("lotus_atoll"))
add("Fishing", "Torrhus Canyon", fishing["Torrhus Canyon"])

LAPIS = ["LAPIS_ARMOR_HELMET", "LAPIS_ARMOR_CHESTPLATE", "LAPIS_ARMOR_LEGGINGS", "LAPIS_ARMOR_BOOTS"]
MINER = ["MINER_HELMET", "MINER_CHESTPLATE", "MINER_LEGGINGS", "MINER_BOOTS"]
add("Mining", "Deep Caverns", LAPIS, MINER, mob_drops("mining_2"))
add("Mining", "Dwarven Mines", mob_drops("mining_3"), ghosts)
add("Mining", "Crystal Hollows", sheet("Mining", "Crystal Nucleus"), sheet("Mining", "Misc"), mob_drops("crystal_hollows"))
add("Mining", "Glacite Mineshafts", sheet("Mining", "Corpses"), mob_drops("mineshaft"))

pests = [item for pest in garden["pest_rare_drops"].values() for item in pest]
add("Farming", "Garden", sheet("Misc", "Garden"), pests, mob_drops("garden"))
add("Farming", "Farming Islands", ["CROPIE", "SQUASH", "FERMENTO", "HELIANTHUS"], mob_drops("farming_1"))

add("Misc", "Hub", mob_drops("hub", r"^(?!.*(Minos|Cretan|Gaia|Harpy|Lynx|Sphinx|Nymph|Minotaur|Inquisitor|Revenant|Champion|Sven)).*"))
add("Misc", "Diana", sheet("Misc", "Diana"), diana)
add("Misc", "Spider's Den", mob_drops("combat_1", r"^(?!Tarantula Broodfather).*"), sheet("Misc", "Arachne"))
add("Misc", "The End", mob_drops("combat_3", r"^(?!Voidgloom|.*Dragon).*"), sheet("Misc", "Endstone Protector"))
add("Misc", "Dragons", sheet("Misc", "Ender Dragons"), dragons, mob_drops("combat_3", r"Dragon"))
add("Misc", "Crimson Isle", mob_drops("crimson_isle", r"^(?!Inferno).*"))
add("Misc", "The Park", mob_drops("foraging_1", r"^(?!Sven).*"))
add("Misc", "Galatea", mob_drops("foraging_2"))
add("Misc", "Lushlands", mob_drops("foraging_3"))
add("Misc", "The Rift", mob_drops("rift", r"^(?!Riftstalker).*"))
add("Misc", "Winter", mob_drops("winter"))
add("Misc", "Gifts", sheet("Misc", "Gifts"), mob_drops("None_", None))
add("Misc", "Shiny Pigs", sheet("Misc", "Shiny Pigs"))
add("Misc", "Enchanting", sheet("Misc", "Enchanting"))
add("Misc", "Combat", sheet("Misc", "Combat"), mob_drops("dynamic"))
add("Misc", "Pets", sheet("Misc", "Pets"))

# ------------------------------------------------- sea creature catch lines
creatures = []
areas = load("skyhanni/constants/SeaCreatures.json")
for area in areas.values():
    for name, data in area.get("sea_creatures", {}).items():
        message = data.get("chat_message")
        if message:
            creatures.append({"name": name, "message": strip(message)})

# every catalog item can be recognised by name in a chat or sack message
names = {}
for key, item in items.items():
    names.setdefault(norm(item["name"]), key)
for entry in tracker:
    if len(entry["items"]) == 1:
        names.setdefault(norm(entry["name"]), entry["items"][0])

with open(OUT, "w", encoding="utf-8") as handle:
    json.dump({"items": items, "names": names, "tracker": tracker, "log": log, "creatures": creatures},
              handle, ensure_ascii=False, separators=(",", ":"))

print(f"items {len(items)}  tracker {len(tracker)}  log sources {len(log)}  creatures {len(creatures)}")
print(f"log entries {sum(len(s['items']) for s in log)}  unique {len({i for s in log for i in s['items']})}")
for source in log:
    print(f"  {source['tab']}/{source['source']}: {len(source['items'])}")
print(f"unmatched tracker names {len(unmatched)}")
for entry in unmatched:
    print("  ", " | ".join(entry))
