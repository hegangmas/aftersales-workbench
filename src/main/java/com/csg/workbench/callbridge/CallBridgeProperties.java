package com.csg.workbench.callbridge;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "workbench.callbridge")
public class CallBridgeProperties {
    private boolean enabled = true;
    private int port = 8000;
    private String bindAddress = "0.0.0.0";
    private String apiKey = "";
    private String recordingsDir = "./data/callbridge-recordings";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public String getBindAddress() {
        return bindAddress;
    }

    public void setBindAddress(String bindAddress) {
        this.bindAddress = bindAddress;
    }

    public String getApiKey() {
        return apiKey == null ? "" : apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getRecordingsDir() {
        return recordingsDir;
    }

    public void setRecordingsDir(String recordingsDir) {
        this.recordingsDir = recordingsDir;
    }
}
