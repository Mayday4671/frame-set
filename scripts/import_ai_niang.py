#!/usr/bin/env python3
"""
将 ai-niang-characters.json 与 ai-niang-fanworks.json 生成幂等 MariaDB 导入 SQL：
1. 将 18 位 AI 娘化角色（69 张图）导入人像颜值库（tbl_ref_item / tbl_ref_image / tbl_ref_facet / tbl_ref_item_facet）；
2. 将 18 位角色档案 + 69 张多图 + 29 条二创作品导入专题表（tbl_ai_niang_*），并自动关联 ref_item_id。
"""

import hashlib
import json
import sys
from pathlib import Path


def sql_str(value) -> str:
    if value is None:
        return "NULL"
    s = str(value)
    escaped = (
        s.replace("\\", "\\\\")
        .replace("'", "\\'")
        .replace("\r", "\\r")
        .replace("\n", "\\n")
        .replace("\0", "")
    )
    return f"'{escaped}'"


def sql_int(value) -> str:
    if value is None:
        return "NULL"
    return str(int(value))


def build_character_prompt(ch: dict) -> str:
    name = (ch.get("name") or "").strip()
    tagline = (ch.get("tagline") or "").strip()
    features = [f.strip() for f in (ch.get("appearance_features") or []) if f and f.strip()]
    intro = (ch.get("intro") or "").strip()
    parts = [f"二次元拟人化女性角色「{name}」"]
    if tagline:
        parts.append(f"核心特色：{tagline}")
    if features:
        parts.append("外观特征：" + "、".join(features))
    header = "，".join(parts) + "。"
    if intro:
        return f"{header}\n{intro}"
    return header


def infer_hair_length(ch: dict) -> str | None:
    text = " ".join([
        ch.get("tagline") or "",
        ch.get("intro") or "",
        *(ch.get("appearance_features") or []),
    ])
    if any(k in text for k in ("长发", "双马尾", "长直发", "马尾", "长卷发", "及腰")):
        return "long"
    if any(k in text for k in ("中长发", "及肩")):
        return "medium-long"
    if any(k in text for k in ("短发", "波波头", "齐耳")):
        return "short"
    if "中发" in text:
        return "medium"
    return None


def main():
    chars_path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("ai-niang-characters.json")
    works_path = Path(sys.argv[2]) if len(sys.argv) > 2 else Path("ai-niang-fanworks.json")
    out_path = Path(sys.argv[3]) if len(sys.argv) > 3 else None

    chars_doc = json.loads(chars_path.read_text(encoding="utf-8"))
    works_doc = json.loads(works_path.read_text(encoding="utf-8"))

    topic_url = chars_doc.get("source", {}).get("topic_url") or "https://genderswapai.com/zh-CN/ai-gijinka"
    source_key = "ai-niang"
    source_name = "AI 娘化 · Gender Swap AI"

    lines: list[str] = [
        "SET NAMES utf8mb4;",
        "START TRANSACTION;",
        "",
        "-- 1. 人像颜值库新增「AI 娘化」类型筛选标签",
        "INSERT INTO tbl_ref_facet (library, group_key, value_key, label, sort_order, enabled, content_sensitive)",
        "VALUES ('portrait', 'type', 'ai-niang', 'AI 娘化', 3, 1, 0)",
        "ON DUPLICATE KEY UPDATE label = VALUES(label), enabled = 1;",
        "",
        "SET @facet_ai_niang_id = (SELECT id FROM tbl_ref_facet WHERE library = 'portrait' AND group_key = 'type' AND value_key = 'ai-niang' LIMIT 1);",
        "",
    ]

    for idx, ch in enumerate(chars_doc.get("characters", []), start=1):
        slug = (ch.get("slug") or f"char-{idx}").strip().lower()
        name = (ch.get("name") or slug).strip()
        tagline = (ch.get("tagline") or "").strip()
        model_name = (ch.get("model") or "").strip()
        model_vendor = ch.get("model_vendor")
        aliases = ch.get("aliases") or []
        intro = (ch.get("intro") or "").strip()
        note = (ch.get("note") or "").strip()
        features = ch.get("appearance_features") or []
        creator = (ch.get("creator") or "").strip() or None
        creator_license = (ch.get("creator_license") or "").strip() or None
        profile_url = (ch.get("profile_url") or topic_url).strip()
        origin_links = ch.get("origin_links") or []
        images = [im for im in (ch.get("images") or []) if im.get("url")]

        ext_id = f"ai-niang-{slug}"
        ref_title = (f"{name} · {tagline}" if tagline else name)[:180]
        ref_desc = (intro or tagline or model_name)[:1200]
        ref_prompt = build_character_prompt(ch)
        first_author = creator or next(((im.get("author") or "").strip() for im in images if (im.get("author") or "").strip()), None)

        lines.append(f"-- 角色 #{idx}: {name} ({slug})")
        lines.append(
            "INSERT INTO tbl_ref_item "
            "(library, source_key, external_id, title, description, prompt, source_name, source_url, author, license, content_sensitive, published) "
            f"VALUES ('portrait', {sql_str(source_key)}, {sql_str(ext_id)}, {sql_str(ref_title)}, {sql_str(ref_desc)}, {sql_str(ref_prompt)}, "
            f"{sql_str(source_name)}, {sql_str(profile_url)}, {sql_str(first_author)}, {sql_str(creator_license)}, 0, 1) "
            "ON DUPLICATE KEY UPDATE "
            "title = VALUES(title), description = VALUES(description), prompt = VALUES(prompt), "
            "source_name = VALUES(source_name), source_url = VALUES(source_url), author = VALUES(author), "
            "license = VALUES(license), published = 1;"
        )
        lines.append(
            f"SET @ref_id = (SELECT id FROM tbl_ref_item WHERE library = 'portrait' AND source_key = {sql_str(source_key)} AND external_id = {sql_str(ext_id)} LIMIT 1);"
        )
        lines.append("DELETE FROM tbl_ref_image WHERE item_id = @ref_id;")
        for pos, im in enumerate(images):
            variant_label = (im.get("variant") or "参考图").strip()
            img_title = (im.get("title") or f"{name} · {variant_label}").strip()[:180]
            cam_view = "'front'" if variant_label == "立绘" else "NULL"
            lines.append(
                "INSERT INTO tbl_ref_image (item_id, position, url, thumbnail_url, variant, camera_view, alt, width, height) "
                f"VALUES (@ref_id, {pos}, {sql_str(im['url'])}, {sql_str(im['url'])}, 'reference', {cam_view}, "
                f"{sql_str(img_title)}, {sql_int(im.get('width'))}, {sql_int(im.get('height'))});"
            )

        lines.append("INSERT IGNORE INTO tbl_ref_item_facet (item_id, facet_id) VALUES (@ref_id, @facet_ai_niang_id);")
        hair_len = infer_hair_length(ch)
        if hair_len:
            lines.append(
                "INSERT IGNORE INTO tbl_ref_item_facet (item_id, facet_id) "
                f"SELECT @ref_id, id FROM tbl_ref_facet WHERE library = 'portrait' AND group_key = 'hair-length' AND value_key = {sql_str(hair_len)} LIMIT 1;"
            )

        # 写入专题角色主表与多图表
        lines.append(
            "INSERT INTO tbl_ai_niang_character "
            "(slug, name, tagline, model_name, model_vendor, aliases_json, intro, note, appearance_features_json, "
            "creator, creator_license, profile_url, origin_links_json, ref_item_id, sort_order, published) "
            f"VALUES ({sql_str(slug)}, {sql_str(name)}, {sql_str(tagline)}, {sql_str(model_name)}, {sql_str(model_vendor)}, "
            f"{sql_str(json.dumps(aliases, ensure_ascii=False))}, {sql_str(intro)}, {sql_str(note)}, "
            f"{sql_str(json.dumps(features, ensure_ascii=False))}, {sql_str(first_author)}, {sql_str(creator_license)}, "
            f"{sql_str(profile_url)}, {sql_str(json.dumps(origin_links, ensure_ascii=False))}, @ref_id, {idx}, 1) "
            "ON DUPLICATE KEY UPDATE "
            "name = VALUES(name), tagline = VALUES(tagline), model_name = VALUES(model_name), model_vendor = VALUES(model_vendor), "
            "aliases_json = VALUES(aliases_json), intro = VALUES(intro), note = VALUES(note), "
            "appearance_features_json = VALUES(appearance_features_json), creator = VALUES(creator), "
            "creator_license = VALUES(creator_license), profile_url = VALUES(profile_url), "
            "origin_links_json = VALUES(origin_links_json), ref_item_id = VALUES(ref_item_id), sort_order = VALUES(sort_order), published = 1;"
        )
        lines.append(
            f"SET @char_id = (SELECT id FROM tbl_ai_niang_character WHERE slug = {sql_str(slug)} LIMIT 1);"
        )
        lines.append("DELETE FROM tbl_ai_niang_image WHERE character_id = @char_id;")
        for pos, im in enumerate(images, start=1):
            lines.append(
                "INSERT INTO tbl_ai_niang_image "
                "(character_id, variant, title, url, alt, author, license, source_url, width, height, content_type, bytes, sort_order) "
                f"VALUES (@char_id, {sql_str((im.get('variant') or '参考图').strip())}, "
                f"{sql_str((im.get('title') or name).strip()[:200])}, {sql_str(im['url'])}, "
                f"{sql_str((im.get('alt') or name).strip()[:200])}, {sql_str((im.get('author') or '').strip() or None)}, "
                f"{sql_str((im.get('license') or '').strip() or None)}, {sql_str((im.get('source_url') or '').strip() or None)}, "
                f"{sql_int(im.get('width'))}, {sql_int(im.get('height'))}, {sql_str(im.get('content_type'))}, "
                f"{sql_int(im.get('bytes'))}, {pos});"
            )
        lines.append("")

    lines.append("-- 2. 导入 29 条 AI 娘化二创作品合集")
    for idx, w in enumerate(works_doc.get("works", []), start=1):
        url = (w.get("url") or "").strip()
        if not url:
            continue
        url_hash = hashlib.sha256(url.encode("utf-8")).hexdigest()
        title = (w.get("title") or "").strip()[:240]
        author = (w.get("author") or "").strip() or None
        platform = (w.get("platform") or "其他").strip()[:64]
        pub_date = (w.get("date") or "").strip() or None
        collection = (w.get("collection") or "").strip() or None
        lines.append(
            "INSERT INTO tbl_ai_niang_fanwork (title, author, platform, published_date, url, url_hash, collection_name, sort_order, published) "
            f"VALUES ({sql_str(title)}, {sql_str(author)}, {sql_str(platform)}, {sql_str(pub_date)}, {sql_str(url)}, "
            f"{sql_str(url_hash)}, {sql_str(collection)}, {idx}, 1) "
            "ON DUPLICATE KEY UPDATE "
            "title = VALUES(title), author = VALUES(author), platform = VALUES(platform), "
            "published_date = VALUES(published_date), collection_name = VALUES(collection_name), sort_order = VALUES(sort_order), published = 1;"
        )

    lines.append("")
    lines.append("COMMIT;")
    sql = "\n".join(lines) + "\n"
    if out_path:
        out_path.write_text(sql, encoding="utf-8")
    else:
        sys.stdout.buffer.write(sql.encode("utf-8"))


if __name__ == "__main__":
    main()
