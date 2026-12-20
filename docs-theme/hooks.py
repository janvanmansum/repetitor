"""
MkDocs hooks, see 'hooks' in mkdocs.yml.

MkDocs makes one search page and one 404 page, in the root of the site, and the language that is built last would
overwrite them. These hooks give every translation a search page of its own (/nl/search.html), and keep the 404 page in
the main language. js/search-language.js then limits the results to the language of the search page.
"""

from pathlib import Path


def _translation(config):
    """The language that is being built, or None for the main language, which is in the root of the site."""
    main = next(language.locale for language in config.plugins["i18n"].config.languages if language.default)
    current = str(config.theme["locale"])
    return None if current == main else current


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
