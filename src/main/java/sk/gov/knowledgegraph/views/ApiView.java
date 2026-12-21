package sk.gov.knowledgegraph.views;

import com.vaadin.flow.component.Html;
import com.vaadin.flow.component.dependency.CssImport;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Main;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

@Route(value = "api", layout = MainView.class)
@PageTitle("API")
@CssImport("./styles/idsk-frontend-2.8.0.min.css")
public class ApiView extends Div {

    public ApiView() {
        setId("api-view");

        addClassName("govuk-width-container");

        Main main = new Main();
        main.addClassName("govuk-main-wrapper");
        main.setId("main-content");
        add(main);

        Div whiteSpace = new Div();
        whiteSpace.addClassName("app-whitespace-highlight");
        main.add(whiteSpace);

        Div dataResults = new Div();
        dataResults.addClassName("govuk-grid-column-full");
        whiteSpace.add(dataResults);

        H1 h1 = new H1();
        h1.addClassName("idsk-search-results__title");
        h1.add(new Html("<div align=\"center\">Znalosti.sk API</div>"));

        whiteSpace.add(h1);

        String dbIdParam = param("db-id", "Identifikátor databázy, voči ktorej sa má operácia vykonať. Ak nie je uvedený, použije sa predvolená databáza"
                + " (viď \"Predvolená databáza znalosti.sk\"). Zoznam možných hodnôt je možné získať zo \"Zoznam databáz znalosti.sk\".", false);
        String graphFormats = list("application/ld+json", "application/rdf+xml", "application/xml", "text/xml", "text/turtle", "application/x-turtle",
                "application/n-triples", "text/plain");

        // SPARQL
        add(new Html("<div class=\"govuk-heading-m\">Dopyty nad SPARQL Endpointom</div>"));
        add(new Html(
                "<div><b>Popis: </b><br />Operácia na dopytovanie nad SPARQL endpointom zverejneným na znalosti.gov.sk. Výstupom operácie je výsledok SPARQL dopytu vo formáte podľa parametra Accept.</div>"));
        add(new Html(
                "<div class=\"govuk-inset-text\"><div class=govuk-link>POST /api/sparql?Accept={accept}&q={query}&named-graph-uri={named-graph-uri}&db-id={db-id}</div></div>"));
        add(new Html("<div><b>URL parametre: </b><ul>"
                + param("Accept", "Formát výstupu, povolené hodnoty sú uvedené nižšie podľa typu dopytu.", true)
                + param("q", "URL Encoded SPARQL query. Podporované sú SELECT, ASK a CONSTRUCT dopyty.", true)
                + param("named-graph-uri", "IRI pomenovaného grafu (named graph) v databáze. Dopyt potom vidí iba tento graf a dáta v ňom je potrebné"
                        + " dopytovať cez GRAPH, napr. <code>SELECT * WHERE { GRAPH ?g { ?s ?p ?o } }</code>. Bez GRAPH dopyt nevráti nič.", false)
                + dbIdParam + "</ul></div>"));
        add(new Html("<div><b>Povolené hodnoty parametra \"Accept\" pre ASK query: </b>"
                + list("application/sparql-results+json", "application/json", "text/boolean") + "</div>"));
        add(new Html("<div><b>Povolené hodnoty parametra \"Accept\" pre SELECT query: </b>"
                + list("application/xml", "application/sparql-results+xml", "text/csv", "text/tab-separated-values") + "</div>"));
        add(new Html("<div><b>Povolené hodnoty parametra \"Accept\" pre CONSTRUCT query: </b>" + graphFormats + "</div>"));
        add(new Html("<div><b>Príklady volania: </b></div>"));
        add(new Html("<div class=\"govuk-inset-text\">"
                + "<p>curl --location --request POST 'https://znalosti.gov.sk/api/sparql?Accept=application%2Fxml&q=SELECT%20%2A%20WHERE%20%7B%20%3Fs%20%3Fp%20%3Fo%20%7D%20LIMIT%2010'</p>"
                + "<p>curl --location --request POST 'https://znalosti.gov.sk/api/sparql?Accept=text%2Fturtle&q=CONSTRUCT%20%7B%20%3Fs%20%3Fp%20%3Fo%20%7D%20WHERE%20%7B%20%3Fs%20%3Fp%20%3Fo%20%7D%20LIMIT%2010'</p>"
                + "<p>curl --location --request POST 'https://znalosti.gov.sk/api/sparql?Accept=text%2Fcsv&named-graph-uri=https%3A%2F%2Fdata.gov.sk%2Fid%2Fegov%2Fisvs%2F63&q=SELECT%20%28COUNT%28%2A%29%20AS%20%3Fn%29%20WHERE%20%7B%20GRAPH%20%3Fg%20%7B%20%3Fs%20%3Fp%20%3Fo%20%7D%20%7D'</p>"
                + "</div>"));
        gap();

        // list-dbs
        add(new Html("<div class=\"govuk-heading-m\">Zoznam databáz znalosti.sk</div>"));
        add(new Html(
                "<div><b>Popis: </b><br />Zoznam databáz znalosti.sk. Znalosti.sk podporuje viacero verzií databáz pre zabezpečenie kompatibility medzi integrujúcimi sa subjektami. Rôzne verzie databáz znalosti.sk reprezentujú rôzne verzie Centrálneho modelu údajov, ktoré vznikajú v priebehu času. Výstupom je JSON pole identifikátorov databáz.</div>"));
        add(new Html("<div class=\"govuk-inset-text\"><div class=\"govuk-link\">GET /api/list-dbs</div></div>"));
        add(new Html("<div><b>Príklad volania: </b></div>"));
        add(new Html("<div class=\"govuk-inset-text\"><p>curl --location --request GET 'https://znalosti.gov.sk/api/list-dbs'</p></div>"));
        gap();

        // default-db
        add(new Html("<div class=\"govuk-heading-m\">Predvolená databáza znalosti.sk</div>"));
        add(new Html(
                "<div><b>Popis: </b><br />Identifikátor databázy, ktorá sa použije, ak volanie neobsahuje parameter db-id. Výstupom je JSON objekt v tvare <code>{\"repoId\": \"...\"}</code>.</div>"));
        add(new Html("<div class=\"govuk-inset-text\"><div class=\"govuk-link\">GET /api/default-db</div></div>"));
        add(new Html("<div><b>Príklad volania: </b></div>"));
        add(new Html("<div class=\"govuk-inset-text\"><p>curl --location --request GET 'https://znalosti.gov.sk/api/default-db'</p></div>"));
        gap();

        // export-db
        add(new Html("<div class=\"govuk-heading-m\">Export databázy znalosti.sk</div>"));
        add(new Html(
                "<div><b>Popis: </b><br />Operácia na export databázy znalosti.gov.sk. Výstupom operácie je export databázy vo formáte podľa parametra Accept.</div>"));
        add(new Html("<div class=\"govuk-inset-text\"><div class=govuk-link>GET /api/export-db?Accept={accept}&db-id={db-id}</div></div>"));
        add(new Html("<div><b>URL parametre: </b><ul>"
                + param("Accept", "Formát výstupu, povolené hodnoty sú uvedené nižšie. Ak nie je uvedený, výstup je vo formáte RDF/XML.", false)
                + dbIdParam + "</ul></div>"));
        add(new Html("<div><b>Povolené hodnoty parametra \"Accept\": </b>" + graphFormats + "</div>"));
        add(new Html("<div><b>Príklady volania: </b></div>"));
        add(new Html("<div class=\"govuk-inset-text\">"
                + "<p>curl --location --request GET 'https://znalosti.gov.sk/api/export-db?Accept=application%2Fxml'</p>"
                + "<p>curl --location --request GET 'https://znalosti.gov.sk/api/export-db?Accept=text%2Fturtle&db-id={db-id}'</p>"
                + "</div>"));
        gap();

        // resource
        add(new Html("<div class=\"govuk-heading-m\">Vráť všetky znalosti o URI</div>"));
        add(new Html(
                "<div><b>Popis: </b><br />Vráti všetky trojice, v ktorých je zadané URI subjektom alebo objektom, vo formáte podľa parametra Accept.</div>"));
        add(new Html("<div class=\"govuk-inset-text\">"
                + "<div class=govuk-link>GET /api/resource?uri={URI}&Accept={accept}&db-id={db-id}</div>"
                + "<div class=govuk-link>POST /api/resource?uri={URI}&Accept={accept}&db-id={db-id}</div>"
                + "</div>"));
        add(new Html("<div><b>URL parametre: </b><ul>"
                + param("uri", "URI zdroja.", true)
                + param("Accept", "Formát výstupu, povolené hodnoty sú uvedené nižšie. Pri POST sú podporované iba application/ld+json a application/rdf+xml.", true)
                + dbIdParam + "</ul></div>"));
        add(new Html("<div><b>Povolené hodnoty parametra \"Accept\": </b>" + graphFormats + "</div>"));
        add(new Html("<div><b>Príklad volania: </b></div>"));
        add(new Html(
                "<div class=\"govuk-inset-text\"><p>curl --location --request GET 'https://znalosti.gov.sk/api/resource?uri=https%3A%2F%2Fdata.gov.sk%2Fdef%2Fsex%2F1&Accept=text%2Fturtle'</p></div>"));
        gap();

        // search
        add(new Html("<div class=\"govuk-heading-m\">Vyhľadávaj v znalostiach</div>"));
        add(new Html(
                "<div><b>Popis: </b><br />Fulltextové vyhľadávanie v textových hodnotách. Výstupom je JSON pole nájdených trojíc (subject, property, object, graph, graphName).</div>"));
        add(new Html("<div class=\"govuk-inset-text\"><div class=govuk-link>GET /api/search?q={searchString}&db-id={db-id}</div></div>"));
        add(new Html("<div><b>URL parametre: </b><ul>"
                + param("q", "Hľadaný text.", true)
                + dbIdParam + "</ul></div>"));
        add(new Html("<div><b>Príklad volania: </b></div>"));
        add(new Html("<div class=\"govuk-inset-text\"><p>curl --location --request GET 'https://znalosti.gov.sk/api/search?q=pohlavie'</p></div>"));
        gap();
    }


    private void gap() {
        add(new Html("<div><br></div>"));
        add(new Html("<div><br></div>"));
    }


    private static String param(String name, String description, boolean required) {
        return "<li><span style=\"text-decoration: underline;\">" + name + "</span> - " + description + " <b>" + (required ? "Required" : "Optional")
                + "</b></li>";
    }


    private static String list(String... values) {
        StringBuilder sb = new StringBuilder("<ul>");
        for (String v : values) {
            sb.append("<li><span style=\"text-decoration: underline;\">").append(v).append("</span></li>");
        }
        return sb.append("</ul>").toString();
    }

}
