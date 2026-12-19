package sk.gov.knowledgegraph.model;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.commons.io.IOUtils;
import org.apache.http.client.ClientProtocolException;
import org.apache.http.client.methods.HttpPut;
import org.apache.http.entity.ByteArrayEntity;
import org.apache.http.entity.ContentType;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.eclipse.rdf4j.model.IRI;
import org.eclipse.rdf4j.model.Model;
import org.eclipse.rdf4j.model.Resource;
import org.eclipse.rdf4j.model.Statement;
import org.eclipse.rdf4j.model.Value;
import org.eclipse.rdf4j.model.impl.LinkedHashModel;
import org.eclipse.rdf4j.model.util.Statements;
import org.eclipse.rdf4j.model.util.Values;
import org.eclipse.rdf4j.query.BindingSet;
import org.eclipse.rdf4j.query.QueryLanguage;
import org.eclipse.rdf4j.query.TupleQuery;
import org.eclipse.rdf4j.query.TupleQueryResult;
import org.eclipse.rdf4j.repository.Repository;
import org.eclipse.rdf4j.repository.RepositoryConnection;
import org.eclipse.rdf4j.repository.config.RepositoryConfig;
import org.eclipse.rdf4j.repository.manager.RemoteRepositoryManager;
import org.eclipse.rdf4j.repository.manager.RepositoryManager;
import org.eclipse.rdf4j.repository.sail.config.SailRepositoryConfig;
import org.eclipse.rdf4j.rio.RDFFormat;
import org.eclipse.rdf4j.rio.RDFParseException;
import org.eclipse.rdf4j.rio.RDFParser;
import org.eclipse.rdf4j.rio.Rio;
import org.eclipse.rdf4j.rio.helpers.BasicParserSettings;
import org.eclipse.rdf4j.rio.helpers.StatementCollector;
import org.eclipse.rdf4j.sail.nativerdf.config.NativeStoreConfig;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.Data;
import lombok.Getter;
import lombok.AccessLevel;
import lombok.extern.slf4j.Slf4j;
import sk.gov.knowledgegraph.model.exception.ErrorCode;
import sk.gov.knowledgegraph.model.exception.KnowledgeGraphException;

@Data
@Slf4j
public class RepositoryPool {

    private static final String CONTEXT_CONFIG_FILE = "abox/znalosti.gov.sk-data/import-contexts.ttl";
    private static final String CONTEXT_CONFIG_BASE = "https://data.gov.sk/cmu/";
    private static final String IMPORTED_DB_PREFIX = "znalosti-";

    @Getter(AccessLevel.NONE)
    private final String configuredDefaultRepositoryId;
    private final String dbUrl;
    private final String githubRepositoryUrl;
    private final RestTemplate restTemplate;
    private final Repository refidRepository;
    private final long cacheTtlSeconds;

    private volatile CachedDefault cachedDefault = null;

    private record CachedDefault(String repoId, String version, Instant fetchedAt) {}

    private final Map<String, Repository> repositories = new ConcurrentHashMap<>();

    public RepositoryPool(String defaultRepositoryId, String dbUrl, String githubRepositoryUrl,
            RestTemplate restTemplate, Repository refidRepository, long cacheTtlSeconds) {
        this.configuredDefaultRepositoryId = defaultRepositoryId;
        this.dbUrl = dbUrl;
        this.githubRepositoryUrl = githubRepositoryUrl;
        this.restTemplate = restTemplate;
        this.refidRepository = refidRepository;
        this.cacheTtlSeconds = cacheTtlSeconds;
        RemoteRepositoryManager repositoryManager = new RemoteRepositoryManager(dbUrl);
        repositoryManager.init();
        Repository repo = repositoryManager.getRepository(this.configuredDefaultRepositoryId);
        if (repo != null) {
            this.repositories.put(this.configuredDefaultRepositoryId, repo);
        } else {
            log.error("No database with id: {} on url: {}", this.configuredDefaultRepositoryId, dbUrl);
        }
        loadImportedRepositories();
    }


    /**
     * Doplní do poolu DB importované z tagov/vetiev (znalosti-*), ktoré existujú na RDF4J serveri, ale táto inštancia
     * ich ešte nepozná (reštart aplikácie, import inou inštanciou). Nedostupný server nie je chyba, skúsi sa to znova
     * pri ďalšom volaní.
     */
    private synchronized void loadImportedRepositories() {
        try {
            RemoteRepositoryManager repositoryManager = new RemoteRepositoryManager(dbUrl);
            repositoryManager.init();
            for (String id : repositoryManager.getRepositoryIDs()) {
                if (id.startsWith(IMPORTED_DB_PREFIX) && !repositories.containsKey(id)) {
                    repositories.put(id, repositoryManager.getRepository(id));
                    log.info("Existing database {} loaded from {}", id, dbUrl);
                }
            }
        } catch (RuntimeException e) {
            log.warn("Could not load existing databases from {}: {}", dbUrl, e.getMessage());
        }
    }


    public Set<String> getRepositoryIds() {
        loadImportedRepositories();
        return repositories.keySet();
    }


    public boolean hasRepository(String repositoryId) {
        if (!repositories.containsKey(repositoryId) && repositoryId.startsWith(IMPORTED_DB_PREFIX)) {
            loadImportedRepositories();
        }
        return repositories.containsKey(repositoryId);
    }

    public String getDefaultRepositoryId() {
        return resolveDefault().repoId();
    }


    public Repository getDefaultRepository() {
        return getRepositoryOrDefault(getDefaultRepositoryId(), true);
    }


    public Repository getRepositoryOrDefault(String repositoryId, boolean loadIfExists) {
        if (repositoryId == null) {
            repositoryId = getDefaultRepositoryId();
        }

        if (this.repositories.containsKey(repositoryId)) {
            return this.repositories.get(repositoryId);
        }

        RemoteRepositoryManager repositoryManager = new RemoteRepositoryManager(dbUrl);
        repositoryManager.init();

        Repository repo = repositoryManager.getRepository(repositoryId);
        if (repo == null) {
            log.error("No dababase with id: {} on url: {}", repositoryId, dbUrl);
        } else {
            repositories.put(repositoryId, repo);
            return this.repositories.get(repositoryId);
        }
        
        return this.repositories.get(getDefaultRepositoryId());
    }


    public Repository getRepository(String repositoryId, boolean loadIfExists) {
        if (this.repositories.containsKey(repositoryId)) {
            return this.repositories.get(repositoryId);
        }

        RemoteRepositoryManager repositoryManager = new RemoteRepositoryManager(dbUrl);
        repositoryManager.init();

        Repository repo = repositoryManager.getRepository(repositoryId);
        if (repo == null) {
            log.error("No dababase with id: {} on url: {}", repositoryId, dbUrl);
        } else {
            repositories.put(repositoryId, repo);
            return this.repositories.get(repositoryId);
        }

        return this.repositories.get(repositoryId);
    }


    public Set<String> reloadDbFromBranch(String branchId) throws KnowledgeGraphException {
        Set<String> branchIds = getGithubBranches();

        Set<String> branchesIdToReload = new HashSet<>();

        if (branchId != null && !branchIds.contains(branchId)) {
            throw new KnowledgeGraphException(ErrorCode.BRANCH_TO_RELOAD_DOES_NOT_EXIST, Map.of("branchId", branchId));
        }
        if (branchId != null) {
            branchesIdToReload.add(branchId);
        } else {
            branchesIdToReload.addAll(branchIds);
        }

        Set<String> skipBranches = Set.of("master", "main", "development", "Refactoring", "refid", "refid-test");

        for (String id : branchesIdToReload) {
            if (id == null || id.isBlank() || skipBranches.contains(id)) {
                log.debug("Skipping reloading repository with ID {}", id);
                continue;
            }

            RemoteRepositoryManager repositoryManager = new RemoteRepositoryManager(dbUrl);
            repositoryManager.init();

            //clear existing repository before reloading data
            String newDbId = IMPORTED_DB_PREFIX + id;
            clearRepositoryIfExists(newDbId, repositoryManager);

            try {
                repositories.put(newDbId, createRepository(newDbId, repositoryManager));
                loadFromGithubRef("refs/heads/" + id, newDbId);
            } catch (IOException e) {
                log.warn(e.getMessage(), e);
            }

        }

        return repositories.keySet();
    }


    private CachedDefault resolveDefault() {
        CachedDefault cached = this.cachedDefault;
        if (cached != null && Duration.between(cached.fetchedAt(), Instant.now()).getSeconds() < cacheTtlSeconds) {
            return cached;
        }
        if (refidRepository != null) {
            try (RepositoryConnection conn = refidRepository.getConnection()) {
                TupleQuery query = conn.prepareTupleQuery(QueryLanguage.SPARQL,
                        "PREFIX dcat: <http://www.w3.org/ns/dcat#> " +
                        "PREFIX dct: <http://purl.org/dc/terms/> " +
                        "SELECT ?repoId ?version WHERE { " +
                        "  <https://znalosti.gov.sk/app> dcat:hasCurrentVersion ?v . " +
                        "  ?v dct:identifier ?repoId . " +
                        "  OPTIONAL { ?v dcat:version ?version . } " +
                        "}");
                try (TupleQueryResult result = query.evaluate()) {
                    if (result.hasNext()) {
                        BindingSet row = result.next();
                        String repoId = row.getValue("repoId").stringValue();
                        Value v = row.getValue("version");
                        CachedDefault fresh = new CachedDefault(repoId, v != null ? v.stringValue() : null, Instant.now());
                        this.cachedDefault = fresh;
                        return fresh;
                    }
                }
            } catch (Exception e) {
                log.warn("Could not resolve default repository from refid, using fallback: {}", e.getMessage());
            }
        }
        CachedDefault fallback = new CachedDefault(configuredDefaultRepositoryId, null, Instant.now());
        this.cachedDefault = fallback;
        return fallback;
    }


    public Map<String, String> getCurrentVersionInfo() {
        CachedDefault current = resolveDefault();
        Map<String, String> info = new HashMap<>();
        info.put("repoId", current.repoId());
        if (current.version() != null) {
            info.put("version", current.version());
        }
        return info;
    }


    private Set<String> getGithubBranches() {
        Set<String> branchIds = new HashSet<>();

        ResponseEntity<String> responseEntity = restTemplate.getForEntity(githubRepositoryUrl + "/branches", String.class);
        String branchesJsonStr = responseEntity.getBody();
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

        GithubRef[] jsonObj = new GithubRef[0];
        try {
            jsonObj = mapper.readValue(branchesJsonStr, GithubRef[].class);
        } catch (JsonProcessingException e) {
            log.error(e.getMessage(), e);
        }

        for (int i = 0; i < jsonObj.length; i++) {
            branchIds.add(jsonObj[i].getName());
        }
        return branchIds;
    }


    private Set<String> getGithubTags() {
        Set<String> tagIds = new HashSet<>();

        ResponseEntity<String> responseEntity = restTemplate.getForEntity(githubRepositoryUrl + "/tags", String.class);
        String tagsJsonStr = responseEntity.getBody();
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

        GithubRef[] jsonObj = new GithubRef[0];
        try {
            jsonObj = mapper.readValue(tagsJsonStr, GithubRef[].class);
        } catch (JsonProcessingException e) {
            log.error(e.getMessage(), e);
        }

        for (int i = 0; i < jsonObj.length; i++) {
            tagIds.add(jsonObj[i].getName());
        }
        return tagIds;
    }


    public Set<String> reloadDbFromTag(String tagId) throws KnowledgeGraphException {
        Set<String> tagIds = getGithubTags();

        if (!tagIds.contains(tagId)) {
            throw new KnowledgeGraphException(ErrorCode.TAG_TO_RELOAD_DOES_NOT_EXIST, Map.of("tagId", tagId));
        }

        RemoteRepositoryManager repositoryManager = new RemoteRepositoryManager(dbUrl);
        repositoryManager.init();

        String newDbId = IMPORTED_DB_PREFIX + tagId;
        clearRepositoryIfExists(newDbId, repositoryManager);

        try {
            repositories.put(newDbId, createRepository(newDbId, repositoryManager));
            loadFromGithubRef("refs/tags/" + tagId, newDbId);
        } catch (IOException e) {
            log.warn(e.getMessage(), e);
        }

        return repositories.keySet();
    }


    /**
     * Vyprázdni DB, ak existuje v poole alebo už len na RDF4J serveri (napr. po reštarte aplikácie
     * alebo ak ju vytvorila iná inštancia nad tým istým serverom).
     */
    private void clearRepositoryIfExists(String dbId, RemoteRepositoryManager repositoryManager) {
        Repository existing = repositories.get(dbId);
        if (existing == null && repositoryManager.hasRepositoryConfig(dbId)) {
            existing = repositoryManager.getRepository(dbId);
        }
        if (existing != null) {
            try (RepositoryConnection conn = existing.getConnection()) {
                conn.clear();
            }
        }
    }


    /**
     * @param ref plne kvalifikovaná referencia (refs/tags/... alebo refs/heads/...), aby nebola nejednoznačná,
     *            ak existuje vetva aj tag s rovnakým menom (GitHub vtedy vráti HTTP 300)
     */
    private void loadFromGithubRef(String ref, String dbId) throws IOException {
        log.debug("Trying to get content of github repository from ref {} and load it to database {}", ref, dbId);
        URL url = URI.create(githubRepositoryUrl + "/zipball/" + ref).toURL();

        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("GET");

        int status = connection.getResponseCode();
        if (status != HttpURLConnection.HTTP_OK) {
            throw new IllegalStateException("Download of " + url + " failed with HTTP status " + status);
        }

        byte[] zipBytes;
        try (InputStream in = connection.getInputStream()) {
            zipBytes = IOUtils.toByteArray(in);
        }

        // First pass: look for import-contexts.json to determine context mappings
        Map<String, String> contextMappings = loadContextMappings(zipBytes);

        // Second pass: load all RDF files using the resolved context mappings
        try (ZipInputStream zipIn = new ZipInputStream(new ByteArrayInputStream(zipBytes));
                RepositoryConnection conn = repositories.get(dbId).getConnection()) {
            ZipEntry entry = null;
            while ((entry = zipIn.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    log.info("Skipping directory {}", entry.getName());
                    continue;
                }
                String relativePath = toRelativePath(entry.getName());
                if (CONTEXT_CONFIG_FILE.equals(relativePath)) {
                    continue;
                }
                log.info("Trying to load file {} to {} database.", entry.getName(), dbId);
                RDFFormat format = RDFFormat
                        .matchFileName(entry.getName(), List.of(RDFFormat.JSONLD, RDFFormat.NTRIPLES, RDFFormat.RDFXML, RDFFormat.TRIG, RDFFormat.TURTLE))
                        .orElse(null);
                if (format == null && entry.getName().toLowerCase().endsWith(".json")) {
                    format = RDFFormat.JSONLD;
                }
                if (format == null) {
                    log.info("Unrecognized RDFFormat for file {}. Unable to load to {} database.", entry.getName(), dbId);
                    continue;
                }
                if (!contextMappings.containsKey(relativePath)) {
                    log.warn("File {} not listed in {} — skipping import", relativePath, CONTEXT_CONFIG_FILE);
                    continue;
                }
                Resource context = resolveContext(relativePath, contextMappings);
                byte[] data = IOUtils.toByteArray(zipIn);
                try (InputStream stream = new ByteArrayInputStream(data)) {
                    //we need to verify validity of loaded data to make sure repository wont be broken
                    RDFParser parser = Rio.createParser(format);
                    parser.getParserConfig().set(BasicParserSettings.VERIFY_URI_SYNTAX, true);
                    parser.getParserConfig().set(BasicParserSettings.FAIL_ON_UNKNOWN_DATATYPES, true);
                    parser.setRDFHandler(new StatementCollector());
                    parser.parse(stream, "http://example.org/base/");

                    conn.begin();
                    conn.add(new ByteArrayInputStream(data), format, context);//needs to load data in memory as conn.add() closes underlying stream
                    conn.commit();
                    log.info("File {} loaded to {} database.", entry.getName(), dbId);
                } catch (Exception e) {
                    log.error("Unable to load file {} to database for following error: {}", entry.getName(), dbId, e.getMessage(), e);
                    continue;
                } finally {
                    if (conn.isActive()) {
                        conn.commit();
                    }
                }

            }
            //FIXME - toto tu je preto ze kontexty nemaju na Githube lokalizaciu co nasledne rozbije search()
            conn.begin();
            conn.add(Statements.statement(Values.iri("https://data.gov.sk/set/catalog/nkod"), Values.iri("http://purl.org/dc/terms/title"),
                    Values.literal("Národný katalóg otvorených dát", "sk"), Values.iri("https://data.gov.sk/set/catalog/nkod")));
            conn.add(Statements.statement(Values.iri("https://data.gov.sk/set/catalog/knowledgegraph"), Values.iri("http://purl.org/dc/terms/title"),
                    Values.literal("Znalostný graf SK", "sk"), Values.iri("https://data.gov.sk/set/catalog/knowledgegraph")));
            conn.add(Statements.statement(Values.iri("https://data.gov.sk/id/egov/isvs/63"), Values.iri("http://purl.org/dc/terms/title"),
                    Values.literal("Centrálny metainformačný systém verejnej správy", "sk"), Values.iri("https://data.gov.sk/id/egov/isvs/63")));
            conn.commit();
        }
        log.info("Finished loading data from ref {} to database {}", ref, dbId);
    }


    /**
     * Scans the zip for import-contexts.ttl (a DCAT DIRECTORY catalog) and parses its
     * dcat:distribution / dcat:downloadURL triples to build a file-path → named-graph map.
     * Throws IllegalStateException if the config file is absent — it is required.
     */
    private Map<String, String> loadContextMappings(byte[] zipBytes) {
        IRI DCAT_DISTRIBUTION = Values.iri("http://www.w3.org/ns/dcat#distribution");
        IRI DCAT_DOWNLOAD_URL = Values.iri("http://www.w3.org/ns/dcat#downloadURL");
        try (ZipInputStream zipIn = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zipIn.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                if (!CONTEXT_CONFIG_FILE.equals(toRelativePath(entry.getName()))) continue;
                Model model = Rio.parse(
                        new ByteArrayInputStream(IOUtils.toByteArray(zipIn)),
                        CONTEXT_CONFIG_BASE, RDFFormat.TURTLE);
                Map<String, String> map = new HashMap<>();
                for (Statement distStmt : model.filter(null, DCAT_DISTRIBUTION, null)) {
                    Resource graph = distStmt.getSubject();
                    Resource dist = (Resource) distStmt.getObject();
                    for (Statement urlStmt : model.filter(dist, DCAT_DOWNLOAD_URL, null)) {
                        String fileUri = urlStmt.getObject().stringValue();
                        if (fileUri.startsWith(CONTEXT_CONFIG_BASE)) {
                            map.put(fileUri.substring(CONTEXT_CONFIG_BASE.length()), graph.stringValue());
                        }
                    }
                }
                log.info("Loaded {} context mapping(s) from {}", map.size(), CONTEXT_CONFIG_FILE);
                return map;
            }
        } catch (RDFParseException e) {
            throw new IllegalStateException(CONTEXT_CONFIG_FILE + " is not valid Turtle: " + e.getMessage(), e);
        } catch (IOException e) {
            log.warn("Failed to parse {}: {}", CONTEXT_CONFIG_FILE, e.getMessage());
        }
        throw new IllegalStateException(
                CONTEXT_CONFIG_FILE + " not found in repository — cannot determine import contexts");
    }


    private String toRelativePath(String zipEntryName) {
        int slash = zipEntryName.indexOf('/');
        return slash >= 0 ? zipEntryName.substring(slash + 1) : zipEntryName;
    }


    private Resource resolveContext(String relativePath, Map<String, String> mappings) {
        String ctx = mappings.get(relativePath);
        return ctx != null ? Values.iri(ctx) : null;
    }


    private Repository createRepository(String repositoryId, RepositoryManager manager) throws ClientProtocolException, IOException {
        // Create repository configuration
        Model configModel = new LinkedHashModel();
        NativeStoreConfig nativeConfig = new NativeStoreConfig("spoc,posc");
        SailRepositoryConfig sailConfig = new SailRepositoryConfig(nativeConfig);
        RepositoryConfig repoConfig = new RepositoryConfig(repositoryId, sailConfig);

        repoConfig.export(configModel);

        // Step 2: Serialize to Turtle
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Rio.write(configModel, out, RDFFormat.TURTLE);
        byte[] turtleBytes = out.toByteArray();
        HttpPut post = new HttpPut(this.dbUrl + "/repositories/" + repositoryId);
        post.setEntity(new ByteArrayEntity(turtleBytes, ContentType.create("text/turtle")));

        try (CloseableHttpClient client = HttpClients.createDefault()) {
            client.execute(post, response -> {
                log.info("Response from RDF4J server for creating repository request: " + response.getStatusLine());
                return null;
            });
        }

        return manager.getRepository(repositoryId);
    }


    public void exportDb(String dbId, RDFFormat rdfFormat, OutputStream out) throws KnowledgeGraphException {
        Repository repository = getRepositoryOrDefault(dbId, true);

        if (repository == null) {
            throw new KnowledgeGraphException(ErrorCode.REPOSITORY_DOES_NOT_EXIST, Map.of("dbId", dbId));
        }

        // Get all statements in the context
        try (RepositoryConnection conn = repository.getConnection()) {
            conn.exportStatements(null, null, null, false, Rio.createWriter(rdfFormat, out));
        }
    }
}
