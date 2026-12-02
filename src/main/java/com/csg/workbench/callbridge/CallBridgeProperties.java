package com.csg.workbench.callbridge;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "workbench.callbridge")
public class CallBridgeProperties {
    private boolean enabled = true;
    private int port = 8000;
    private String bindAddress = "127.0.0.1";
    private String apiKey = "";
    private boolean allowAnonymous = false;
    private String advertisedAddress = "";
    private String apkPath = "./data/callbridge-app.apk";

    public String getApkPath() {
        return apkPath;
    }

    public void setApkPath(String apkPath) {
        this.apkPath = apkPath;
    }

    public String getAdvertisedAddress() {
        return advertisedAddress == null ? "" : advertisedAddress.trim();
    }

    public void setAdvertisedAddress(String advertisedAddress) {
        this.advertisedAddress = advertisedAddress;
    }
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

    public boolean isAllowAnonymous() {
        return allowAnonymous;
    }

    public void setAllowAnonymous(boolean allowAnonymous) {
        this.allowAnonymous = allowAnonymous;
    }

    public String getRecordingsDir() {
        return recordingsDir;
    }

    public void setRecordingsDir(String recordingsDir) {
        this.recordingsDir = recordingsDir;
    }
}
