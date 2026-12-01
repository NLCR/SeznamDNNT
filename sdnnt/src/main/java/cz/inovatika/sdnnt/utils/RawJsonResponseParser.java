package cz.inovatika.sdnnt.utils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.apache.solr.client.solrj.response.ResponseParser;
import org.apache.solr.common.util.NamedList;

/** Keeps the raw JSON response for callers that process Solr's JSON themselves. */
public final class RawJsonResponseParser extends ResponseParser {
    private static final Set<String> CONTENT_TYPES = Set.of("application/json", "text/plain");

    @Override
    public String getWriterType() {
        return "json";
    }

    @Override
    public Set<String> getContentTypes() {
        return CONTENT_TYPES;
    }

    @Override
    public NamedList<Object> processResponse(InputStream body, String encoding) throws IOException {
        Charset charset = encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
        NamedList<Object> response = new NamedList<>();
        response.add("response", new String(body.readAllBytes(), charset));
        return response;
    }
}
