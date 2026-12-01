package cz.inovatika.sdnnt.services.impl;

import static cz.inovatika.sdnnt.index.DntAlephTestUtils.alephImport;
import static cz.inovatika.sdnnt.index.DntAlephTestUtils.dntAlephStream;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.logging.Logger;

import javax.xml.stream.FactoryConfigurationError;
import javax.xml.stream.XMLStreamException;

import cz.inovatika.sdnnt.index.OAIHarvesterTTest;
import cz.inovatika.sdnnt.index.utils.imports.ImporterUtils;
import org.apache.commons.io.IOUtils;
import org.apache.solr.client.solrj.SolrClient;
import org.apache.solr.client.solrj.request.SolrQuery;
import org.apache.solr.client.solrj.SolrServerException;
import org.apache.solr.client.solrj.request.ContentStreamUpdateRequest;
import org.apache.solr.client.solrj.response.QueryResponse;
import org.apache.solr.common.util.ContentStreamBase;
import org.json.JSONObject;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import com.fasterxml.jackson.core.JsonProcessingException;

import cz.inovatika.sdnnt.index.Indexer;
import cz.inovatika.sdnnt.indexer.models.MarcRecord;
import cz.inovatika.sdnnt.it.SolrTestServer;
import cz.inovatika.sdnnt.model.License;
import cz.inovatika.sdnnt.utils.SimplePOST;
import cz.inovatika.sdnnt.utils.SolrJUtilities;

public class IndexerITTest {
    
    public static final Logger LOGGER = Logger.getLogger(IndexerITTest.class.getName());

    public static SolrTestServer prepare;

    @BeforeClass
    public static void beforeClass() throws Exception {
        prepare = new SolrTestServer();
        prepare.setupBeforeClass("catalog");
    }

    @AfterClass
    public static void afterClass() throws Exception {
        prepare.tearDownAfterClass();
    }

    @Before
    public void setUpTest() throws Exception {
        prepare.deleteCores("catalog");
    }

    @Test
    public void testChangeKuratorState() throws JsonProcessingException, FactoryConfigurationError, XMLStreamException, IOException, SolrServerException {
        if (!SolrTestServer.TEST_SERVER_IS_RUNNING) {
            LOGGER.warning(String.format("%s is skipping", this.getClass().getSimpleName()));
            return;
        }

        InputStream resourceAsStream = dntAlephStream("oai_SE_dnnt.xml");
        Assert.assertNotNull(resourceAsStream);
        alephImport(resourceAsStream,36);
        SolrJUtilities.quietCommit(SolrTestServer.getClient(), "catalog");

        SolrQuery solrQuery = new SolrQuery();
        solrQuery.setQuery("identifier:\"oai:aleph-nkp.cz:DNT01-000172209\"");
        QueryResponse catalog = SolrTestServer.getClient().query("catalog", solrQuery);
        long numFound = catalog.getResults().getNumFound();
        Assert.assertTrue(numFound == 1);
        // i granularita musi mit N
        Indexer.changeStavDirect(SolrTestServer.getClient(), "oai:aleph-nkp.cz:DNT01-000172209", "N", "N", License.dnnto.name(),"poznamka",  "test");
        SolrJUtilities.quietCommit(SolrTestServer.getClient(), "catalog");

        solrQuery = new SolrQuery();
        solrQuery.setQuery("identifier:\"oai:aleph-nkp.cz:DNT01-000172209\"");
        catalog = SolrTestServer.getClient().query("catalog", solrQuery);
        Assert.assertTrue(catalog.getResults().getNumFound() == 1);

        MarcRecord changedMarcRercord = MarcRecord.fromIndex(SolrTestServer.getClient(), "oai:aleph-nkp.cz:DNT01-000172209");
        Assert.assertTrue(changedMarcRercord.dntstav != null);
        Assert.assertTrue(changedMarcRercord.dntstav.size() == 1);
        Assert.assertTrue(changedMarcRercord.dntstav.getFirst().equals("N"));
        Assert.assertTrue(changedMarcRercord.license == null);
        Assert.assertTrue(changedMarcRercord.historie_kurator_stavu != null);
        Assert.assertTrue(changedMarcRercord.historie_kurator_stavu.length() == 3);

        JSONObject historieStavuJSON = changedMarcRercord.historie_stavu.getJSONObject(2);
        Assert.assertTrue(historieStavuJSON.has("stav"));
        Assert.assertTrue(historieStavuJSON.optString("stav") != null);
        Assert.assertTrue(historieStavuJSON.optString("stav").equals("N"));
        Assert.assertFalse(historieStavuJSON.has("license"));

        JSONObject historieKuratorStavuJSON = changedMarcRercord.historie_kurator_stavu.getJSONObject(2);
        Assert.assertTrue(historieKuratorStavuJSON.has("stav"));
        Assert.assertTrue(historieKuratorStavuJSON.optString("stav") != null);
        Assert.assertTrue(historieKuratorStavuJSON.optString("stav").equals("N"));
        Assert.assertFalse(historieKuratorStavuJSON.has("license"));

        Assert.assertTrue(changedMarcRercord.kuratorstav != null);
        Assert.assertTrue(changedMarcRercord.kuratorstav.size() == 1);
        Assert.assertTrue(changedMarcRercord.kuratorstav.getFirst().equals("N"));

    }

    @Test
    public void testChangeKuratorState_Granularity() throws JsonProcessingException, FactoryConfigurationError, XMLStreamException, IOException, SolrServerException {
        if (!SolrTestServer.TEST_SERVER_IS_RUNNING) {
            LOGGER.warning(String.format("%s is skipping", this.getClass().getSimpleName()));
            return;
        }
        
        //SolrTestServer.TEST_URL;
        InputStream resourceAsStream = IndexerITTest.class.getResourceAsStream("oai_aleph-nkp.cz_SKC01-000083605.json");
        Assert.assertNotNull(resourceAsStream);
        String json = IOUtils.toString(resourceAsStream, "UTF-8");
        Assert.assertNotNull(json);
        
        String url = SolrTestServer.TEST_URL+"catalog/update/json/docs?commit=true";
        SimplePOST.postJSON(url, json);
        
        
        SolrQuery solrQuery = new SolrQuery();
        solrQuery.setQuery("identifier:\"oai:aleph-nkp.cz:SKC01-000083605\"");
        QueryResponse catalog = SolrTestServer.getClient().query("catalog", solrQuery);
        long numFound = catalog.getResults().getNumFound();
        Assert.assertTrue(numFound == 1);

        Indexer.changeStavDirect(SolrTestServer.getClient(), "oai:aleph-nkp.cz:SKC01-000083605","N" , "N", null,"poznamka",  "test");
        SolrJUtilities.quietCommit(SolrTestServer.getClient(), "catalog");

    }


    @Test
    public void testChangePNSStateForPNPX() throws JsonProcessingException, FactoryConfigurationError, XMLStreamException, IOException, SolrServerException {
        if (!SolrTestServer.TEST_SERVER_IS_RUNNING) {
            LOGGER.warning(String.format("%s dxInputStream skipping", this.getClass().getSimpleName()));
            return;
        }

        InputStream dxInputStream =  OAIHarvesterTTest.class.getResourceAsStream("skc/update/dx_rec.json");
        String dxRec = IOUtils.toString(dxInputStream, "UTF-8");

        InputStream nInputStream =  OAIHarvesterTTest.class.getResourceAsStream("skc/update/n_rec.json");
        String nRec = IOUtils.toString(nInputStream, "UTF-8");

        Assert.assertNotNull(dxInputStream);

        try(SolrClient client = SolrTestServer.getClient("catalog")) {
            ContentStreamUpdateRequest request1 =
                    new ContentStreamUpdateRequest("/update/json/docs");
            request1.addContentStream(
                    new ContentStreamBase.StringStream(dxRec, "application/json")
            );
            client.request(request1);


            ContentStreamUpdateRequest request2 =
                    new ContentStreamUpdateRequest("/update/json/docs");

            request2.addContentStream(
                    new ContentStreamBase.StringStream(nRec, "application/json")
            );
            client.request(request2);

            client.commit();
        }

        // DX
        SolrQuery solrQuery  = new SolrQuery();
        solrQuery.setQuery("identifier:\"oai:aleph-nkp.cz:SKC01-000683439\"");
        QueryResponse catalog = SolrTestServer.getClient().query("catalog", solrQuery);
        Assert.assertTrue(catalog.getResults().getNumFound() == 1);

        MarcRecord changedMarcRercord = MarcRecord.fromIndex(SolrTestServer.getClient(), "oai:aleph-nkp.cz:SKC01-000683439");
        Assert.assertTrue(changedMarcRercord.dntstav != null);
        Assert.assertTrue(changedMarcRercord.dntstav.size() == 1);
        Assert.assertTrue(changedMarcRercord.dntstav.getFirst().equals("N"));
        Assert.assertTrue(changedMarcRercord.license == null);
        Assert.assertTrue(changedMarcRercord.historie_kurator_stavu != null);
        Assert.assertTrue(changedMarcRercord.historie_kurator_stavu.length() == 5);

        ImporterUtils.changePNState(Logger.getLogger("testLogger"), SolrTestServer.getClient(), Arrays.asList("oai:aleph-nkp.cz:SKC01-000683439"), "kosmas");

        changedMarcRercord = MarcRecord.fromIndex(SolrTestServer.getClient(), "oai:aleph-nkp.cz:SKC01-000683439");
        Assert.assertTrue(changedMarcRercord.dntstav != null);
        Assert.assertTrue(changedMarcRercord.dntstav.size() == 1);
        Assert.assertTrue(changedMarcRercord.dntstav.getFirst().equals("N"));
        Assert.assertTrue(changedMarcRercord.license == null);
        Assert.assertTrue(changedMarcRercord.historie_kurator_stavu != null);
        Assert.assertTrue(changedMarcRercord.kuratorstav.getFirst().equals("DX"));
        Assert.assertTrue(changedMarcRercord.historie_kurator_stavu.length() == 7);

        // pure N

        solrQuery  = new SolrQuery();
        solrQuery.setQuery("identifier:\"oai:aleph-nkp.cz:SKC01-002326581\"");
        catalog = SolrTestServer.getClient().query("catalog", solrQuery);
        Assert.assertTrue(catalog.getResults().getNumFound() == 1);

        changedMarcRercord = MarcRecord.fromIndex(SolrTestServer.getClient(), "oai:aleph-nkp.cz:SKC01-002326581");

        ImporterUtils.changePNState(Logger.getLogger("testLogger"), SolrTestServer.getClient(), Arrays.asList("oai:aleph-nkp.cz:SKC01-002326581"), "kosmas");

        changedMarcRercord = MarcRecord.fromIndex(SolrTestServer.getClient(), "oai:aleph-nkp.cz:SKC01-002326581");

        Assert.assertTrue(changedMarcRercord.dntstav != null);
        Assert.assertTrue(changedMarcRercord.dntstav.size() == 1);
        Assert.assertTrue(changedMarcRercord.dntstav.getFirst().equals("N"));
        Assert.assertTrue(changedMarcRercord.kuratorstav.getFirst().equals("PN"));
        Assert.assertTrue(changedMarcRercord.license == null);
        Assert.assertTrue(changedMarcRercord.historie_kurator_stavu != null);
        Assert.assertTrue(changedMarcRercord.historie_kurator_stavu.length() == 6);
    }
}
