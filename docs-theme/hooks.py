"""
MkDocs hooks, see 'hooks' in mkdocs.yml.

Search: MkDocs makes one search page and one 404 page, in the root of the site, and the language that is built last would
overwrite them. These hooks give every translation a search page of its own (/nl/search.html), and keep the 404 page in
the main language. js/search-language.js then limits the results to the language of the search page.

Resources: docs/resources has the files that are the same in every language, such as the score of the tutorial. A page links to
../resources/Name. The i18n plugin knows them only in the main language; a hook adds them to the others, so that those can link to
the same files.

Documentation of the code: Gradle makes it (./gradlew dokkaGenerate), and it is copied into the website, in /api. When it has
not been made, the website is built without it, and without its item in the menu.
"""

import logging
import os
import shutil
from pathlib import Path

from mkdocs.plugins import event_priority
from mkdocs.structure.files import File

log = logging.getLogger("mkdocs.hooks")

CODE_DOCS = Path(__file__).parent.parent / "build" / "dokka" / "html"
CODE_DOCS_URL = "/api/index.html"  # as in 'nav' in mkdocs.yml
FOOTER = '<div class="footer--content">'  # in the pages of Dokka
RESOURCES = "resources"  # in docs


def _translation(config):
    """The language that is being built, or None for the main language, which is in the root of the site."""
    main = next(language.locale for language in config.plugins["i18n"].config.languages if language.default)
    current = str(config.theme["locale"])
    return None if current == main else current


@event_priority(-100)  # after the i18n plugin, which keeps only the files of the language that is being built
def on_files(files, *, config):
    """Lets the pages of a translation link to docs/resources; those of the main language already can."""
    if _translation(config):
        docs = Path(config["docs_dir"])
        for path in sorted((docs / RESOURCES).rglob("*")):
            if path.is_file():
                files.append(File.generated(config, path.relative_to(docs).as_posix(), abs_src_path=str(path)))
    return files


def on_template_context(context, *, template_name, config):
    if template_name == "search.html" and _translation(config):
        context["base_url"] = ".."  # the page is one directory below the root
    return context


def on_post_template(output_content, *, template_name, config):
    language = _translation(config)
    if template_name not in ("search.html", "404.html") or not language:
        return output_content
    if template_name == "search.html":
        site = Path(config["site_dir"])
        page = (site if site.name == language else site / language) / "search.html"
        page.parent.mkdir(parents=True, exist_ok=True)
        page.write_text(output_content, encoding="utf-8")
    return ""  # MkDocs does not write a template without content


def on_nav(nav, *, config, files):
    """Leaves the documentation of the code out of the menu when there is none, and else makes the link relative.

    MkDocs keeps a link that starts with / as it is, which is wrong when the website is not in the root of its address. It
    does not accept a relative link in mkdocs.yml, because the page is not one of its own.
    """
    found = (CODE_DOCS / "index.html").is_file()
    if not found and not _translation(config):
        log.info("The documentation of the code is left out; './gradlew dokkaGenerate' makes it")
    for section in nav.items:
        for item in list(section.children or []):
            if getattr(item, "url", None) != CODE_DOCS_URL:
                continue
            if found:
                item.url = CODE_DOCS_URL.lstrip("/")
            else:
                section.children.remove(item)
    return nav


def on_post_build(*, config):
    if _translation(config) or not (CODE_DOCS / "index.html").is_file():
        return
    site = Path(config["site_dir"])
    target = site / Path(CODE_DOCS_URL.lstrip("/")).parent
    shutil.copytree(CODE_DOCS, target, dirs_exist_ok=True)
    linked = [_link_to_manual(page, site) for page in target.rglob("*.html")]
    if not any(linked):
        log.warning("The documentation of the code has no link to the manual: its pages have no '%s'", FOOTER)


def _link_to_manual(page, site):
    """Puts a link to the manual at the bottom of a page of Dokka; false when it has no place for it, as in its menu."""
    text = page.read_text(encoding="utf-8")
    if FOOTER not in text:
        return False
    manual = Path(os.path.relpath(site / "index.html", page.parent)).as_posix()
    link = f'<div style="margin-right: 2em"><a class="footer--link" href="{manual}">Manual of repetitor</a></div>'
    page.write_text(text.replace(FOOTER, FOOTER + link, 1), encoding="utf-8")
    return True
