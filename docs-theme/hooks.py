"""MkDocs hook, see 'hooks' in mkdocs.yml."""


def on_post_template(output_content, *, template_name, config):
    """
    All languages share one search page and one 404 page, and the language that is built last would overwrite them.
    Keep those of the main language: MkDocs does not write a template without content.
    """
    main = next(language.locale for language in config.plugins["i18n"].config.languages if language.default)
    if template_name in ("search.html", "404.html") and str(config.theme["locale"]) != main:
        return ""
    return output_content
