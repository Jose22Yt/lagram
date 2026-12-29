#!/usr/bin/env python3
"""Fast static consistency & safety checks for Lagram.

Runs in <1 second locally (including Termux without JDK) and in CI before Gradle.
"""

from __future__ import annotations

import pathlib
import re
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
ERRORS: list[str] = []


def fail(msg: str) -> None:
    ERRORS.append(msg)
    print(f"[FAIL] {msg}")


def ok(msg: str) -> None:
    print(f"[OK]   {msg}")


def check_lagram_config_parity() -> None:
    cfg = ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/LagramConfig.java"
    text = cfg.read_text(encoding="utf-8")

    def extract_method(name: str) -> str:
        m = re.search(rf"public static [^{{]+ {name}\([^)]*\)\s*\{{", text)
        if not m:
            fail(f"Could not find method {name}() in LagramConfig.java")
            return ""
        start = m.end()
        depth = 1
        i = start
        while i < len(text) and depth > 0:
            if text[i] == "{":
                depth += 1
            elif text[i] == "}":
                depth -= 1
            i += 1
        return text[start:i]

    load_body = extract_method("ensureLoaded")
    export_body = extract_method("exportToJson")
    import_body = extract_method("importFromJson")

    loaded_keys = set(re.findall(r'prefs\.get(?:Boolean|Int|String)\("([^"]+)"', load_body))
    exported_keys = set(re.findall(r'obj\.put\("([^"]+)"', export_body))
    imported_keys = set(re.findall(r'obj\.has\("([^"]+)"\)', import_body))

    # turboDownloads is derived from downloadSpeedBoost during export/import
    expected_json_keys = loaded_keys - {"turboDownloads"}

    missing_export = sorted(expected_json_keys - exported_keys)
    missing_import = sorted(expected_json_keys - imported_keys)
    extra_export = sorted(exported_keys - expected_json_keys)
    extra_import = sorted(imported_keys - expected_json_keys)

    if missing_export:
        fail(f"LagramConfig keys missing from exportToJson(): {missing_export}")
    if missing_import:
        fail(f"LagramConfig keys missing from importFromJson(): {missing_import}")
    if extra_export:
        fail(f"LagramConfig unknown keys in exportToJson(): {extra_export}")
    if extra_import:
        fail(f"LagramConfig unknown keys in importFromJson(): {extra_import}")

    if not (missing_export or missing_import or extra_export or extra_import):
        ok(f"LagramConfig key parity verified ({len(expected_json_keys)} keys)")


def check_strings_xml() -> None:
    xml_files = [
        ROOT / "TMessagesProj/src/main/res/values/strings.xml",
        ROOT / "TMessagesProj/src/main/res/values-es/strings.xml",
    ]
    for path in xml_files:
        if not path.exists():
            continue
        try:
            tree = ET.parse(path)
        except ET.ParseError as exc:
            fail(f"Invalid XML in {path.relative_to(ROOT)}: {exc}")
            continue

        seen: set[str] = set()
        dups: list[str] = []
        for elem in tree.getroot().findall("string"):
            name = elem.attrib.get("name")
            if not name:
                continue
            if name in seen:
                dups.append(name)
            seen.add(name)
        if dups:
            fail(f"Duplicate string keys in {path.relative_to(ROOT)}: {dups[:10]}")
        else:
            ok(f"{path.relative_to(ROOT)} valid XML ({len(seen)} strings, 0 duplicates)")


def check_build_vars_no_secrets() -> None:
    bv = ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java"
    if not bv.exists():
        fail("BuildVars.java not found")
        return
    text = bv.read_text(encoding="utf-8")
    m_hash = re.search(r'public static String APP_HASH = "([^"]*)";', text)
    allowed_defaults = {
        "",
        "014b35b6184100b085b0d0572f9b5103",  # upstream Telegram default (replaced by CI secrets)
        "obtain your own APP_HASH https://core.telegram.org/api/obtaining_api_id",
    }
    if m_hash and m_hash.group(1) not in allowed_defaults:
        fail("BuildVars.java appears to contain a personal hardcoded APP_HASH secret")
    else:
        ok("BuildVars.java contains no personal hardcoded APP_HASH secret")


def check_lagram_java_files() -> None:
    lagram_files = sorted((ROOT / "TMessagesProj/src").rglob("*Lagram*.java"))
    if not lagram_files:
        fail("No Lagram Java files found")
        return
    for path in lagram_files:
        text = path.read_text(encoding="utf-8")
        if not re.search(r"^\s*package\s+org\.telegram\.", text, re.MULTILINE):
            fail(f"Missing org.telegram package declaration in {path.relative_to(ROOT)}")
    ok(f"Checked {len(lagram_files)} Lagram Java source/test files")


def check_lagram_localized_text() -> None:
    # Client strings are resolved by LocaleController's localization assets;
    # TextView's int overload requires an Android table entry that may not exist.
    ui = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"
    paths = sorted((ui / "lagram").rglob("*.java"))
    paths += [ui / "LagramSettingsActivity.java", ui / "Components/AudioPlayerAlert.java",
              ui / "Components/LagramMusicPlusHelper.java"]
    direct_lookup = re.compile(r"\.(?:setText|setHint)\s*\(\s*R\.string\.(\w+)")
    before = len(ERRORS)
    for path in paths:
        text = path.read_text(encoding="utf-8")
        for match in direct_lookup.finditer(text):
            line = text.count("\n", 0, match.start()) + 1
            fail(f"Direct Android string lookup in {path.relative_to(ROOT)}:{line}: "
                 f"{match.group(1)} must use LocaleController")
    if len(ERRORS) == before:
        ok("Lagram UI text uses LocaleController instead of Android string lookups")


def check_original_chat_controls() -> None:
    ui = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"
    theme = (ui / "ThemeActivity.java").read_text(encoding="utf-8")
    profile = (ui / "ProfileActivity.java").read_text(encoding="utf-8")
    links = (ui / "LinkManager.java").read_text(encoding="utf-8")
    config = (ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/SharedConfig.java").read_text(encoding="utf-8")
    before = len(ERRORS)
    for row, setting, key in [("textSizeRow", "fontSize", "fons_size"), ("bubbleRadiusRow", "bubbleRadius", "bubbleRadius")]:
        if not re.search(rf"\b{row}\s*=\s*rowCount\+\+", theme):
            fail(f"Original Telegram chat control missing: {row}")
        if not re.search(rf"SharedConfig\.{setting}\s*=\s*size", theme):
            fail(f"Original Telegram chat control does not update {setting}")
        if not re.search(rf'preferences\.getInt\("{key}"', config):
            fail(f"Original Telegram preference is not loaded: {key}")
        if f'scrollTo("{row}")' not in links:
            fail(f"Original Telegram deep link missing: {row}")
    for anchor in ["textSizeHeaderRow", "bubbleRadiusHeaderRow"]:
        if f'"{anchor}"' not in profile:
            fail(f"Original Telegram setting not searchable: {anchor}")
    if len(ERRORS) == before:
        ok("Original Telegram text-size/radius controls, preferences, search and links preserved")


def check_lagram_glass_controls() -> None:
    ui = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/lagram"
    cfg = (ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/LagramConfig.java").read_text(encoding="utf-8")
    page = ui / "LagramBubblesActivity.java"
    if not page.exists():
        fail("Lagram bubble controls page is missing")
        return
    text = page.read_text(encoding="utf-8")
    before = len(ERRORS)
    for flag in ("materialExpressiveStyleEnabled", "pearlV4StyleEnabled",
                 "m3eDynamicWallpaperColor", "musicAmbientLightEnabled"):
        if f"public static boolean {flag} = false;" not in cfg:
            fail(f"Flat Lagram must default {flag} to false")
    if "applyPearlReferenceLayout();" in cfg:
        fail("Legacy layout must not overwrite user preferences on startup or reset")
    for binding in ["RealChatMessagesPreviewCell", "CompactDropdownCell", "setMessageTickStyle",
                    "toggleShowBubbleTails", "SharedConfig.bubbleRadius"]:
        if binding not in text:
            fail(f"Lagram bubble control missing: {binding}")
    if "new LagramBubblesActivity()" not in (ui / "LagramAppearanceActivity.java").read_text(encoding="utf-8"):
        fail("Lagram bubbles page is not reachable from Appearance")
    if len(ERRORS) == before:
        ok("Lagram flat defaults, bubble controls and preview bindings verified")


def check_native_glass_composition() -> None:
    java = ROOT / "TMessagesProj/src/main/java"
    before = len(ERRORS)
    for path in ["org/telegram/ui/lagram/LagramGlassEdgeStyle.java",
                 "org/telegram/ui/QrShare/QrGlass.java",
                 "org/telegram/ui/QrShare/RimTune.java"]:
        text = (java / path).read_text(encoding="utf-8")
        if re.search(r"LiteMode|FLAG_(?:CHAT_BLUR|LIQUID_GLASS)", text):
            fail(f"Native Lagram border depends on Telegram effects: {path}")
    engine = (java / "org/telegram/utils/glass/GlassEngine.java").read_text(encoding="utf-8")
    for binding in ["LiteMode.FLAG_CHAT_BLUR", "LiteMode.FLAG_LIQUID_GLASS", "LagramGlassPolicy.blurEnabled", "LagramGlassPolicy.liquidEnabled", "suppressor.updateGlassSettings"]:
        if binding not in engine:
            fail(f"Telegram effect integration missing: {binding}")
    drawable = (java / "org/telegram/ui/Components/blur3/drawable/BlurredBackgroundDrawable.java").read_text(encoding="utf-8")
    if "drawHairlineBorderRadii" not in drawable or "QrGlass.drawSheenRound" in drawable:
        fail("Shared surfaces must keep the uniform hairline border without the QR sheen")
    provider = (java / "org/telegram/ui/Components/blur3/drawable/color/impl/BlurredBackgroundProviderImpl.java").read_text(encoding="utf-8")
    if "QrGlass.controlFill" in provider or "SharedConfig.chatBlurEnabled()" not in provider:
        fail("Surface fill must follow Telegram blur and theme rules")
    if len(ERRORS) == before:
        ok("Native Lagram borders remain independent; Telegram controls blur and Liquid Glass")


def main() -> int:
    check_lagram_config_parity()
    check_strings_xml()
    check_build_vars_no_secrets()
    check_lagram_java_files()
    check_lagram_localized_text()
    check_original_chat_controls()
    check_lagram_glass_controls()
    check_native_glass_composition()
    if ERRORS:
        print(f"\nLagram check failed with {len(ERRORS)} error(s).")
        return 1
    print("\nAll Lagram fast checks passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
