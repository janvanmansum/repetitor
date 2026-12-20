// Shows only the search results in the language of the search page. The index has the pages of all languages; those in
// Dutch are under nl/. This replaces displayResults of search/main.js (MkDocs 1.6.1), so test it after an upgrade.
(function () {
  const dutchPage = document.documentElement.lang === "nl";
  const displayAll = window.displayResults;
  window.displayResults = function (results) {
    displayAll(results.filter(result => result.location.startsWith("nl/") === dutchPage));
  };
})();
