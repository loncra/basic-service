package io.github.loncra.basic.service.ai.api.domain.metadata.mcp.type;

import com.fasterxml.jackson.core.type.TypeReference;
import io.github.loncra.basic.service.ai.api.domain.metadata.mcp.AbstractMcpClientTransportMetadata;
import io.github.loncra.basic.service.ai.api.enumerate.McpClientTypeEnum;
import io.github.loncra.framework.commons.CastUtils;
import io.github.loncra.framework.commons.TimeProperties;
import io.github.loncra.framework.commons.id.metadata.IdValueMetadata;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class McpClientStreamableHttpTransportMetadata extends AbstractMcpClientTransportMetadata {

    public static final String QUERY_PARAMS_KEY = "queryParams";

    public static final String HEADERS_KEY = "headers";

    public static final String BODY_KEY = "body";

    @Serial
    private static final long serialVersionUID = 8125138388121138820L;

    private boolean openConnectionOnStartup;

    private boolean resumableStreams;

    private Map<String, Object> body;

    private String baseUrl;

    private String endpoint;

    private TimeProperties timeout;

    private Map<String, List<String>> headers = new LinkedHashMap<>();

    private Map<String, List<String>> queryParams = new LinkedHashMap<>();

    @Override
    public String getType() {
        return McpClientTypeEnum.STREAMABLE_HTTP.toString();
    }

    @Override
    public void configDefaultValue(Map<String, Object> defaultConfig) {

        if (defaultConfig.containsKey(McpClientStreamableHttpTransportMetadata.BODY_KEY)) {
            List<IdValueMetadata<String, String>> values = CastUtils.convertValue(
                    defaultConfig.get(McpClientStreamableHttpTransportMetadata.BODY_KEY), new TypeReference<>() {
                    }
            );

            values.forEach(s -> body.put(s.getId(), s.getValue()));
        }

        setHttpData(defaultConfig, HEADERS_KEY, headers);

        setHttpData(defaultConfig, QUERY_PARAMS_KEY, queryParams);
    }

    private void setHttpData(
            Map<String, Object> defaultConfig,
            String headersKey,
            Map<String, List<String>> data
    ) {
        if (defaultConfig.containsKey(headersKey)) {
            List<IdValueMetadata<String, String>> values = CastUtils.convertValue(
                    defaultConfig.get(headersKey), new TypeReference<>() {
                    }
            );

            values.forEach(s -> data.computeIfAbsent(s.getId(), k -> new LinkedList<>()).add(s.getValue()));
        }
    }
}
