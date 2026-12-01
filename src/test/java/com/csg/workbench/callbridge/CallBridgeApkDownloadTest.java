package com.csg.workbench.callbridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

class CallBridgeApkDownloadTest {
    @TempDir
    Path directory;

    @Test
    void internalEmployeeCanDownloadOnlyThePublishedFile() throws Exception {
        Path file = directory.resolve("published.apk");
        CallBridgeProperties properties = new CallBridgeProperties();
        properties.setApkPath(file.toString());
        CallBridgeWorkbenchController controller =
            new CallBridgeWorkbenchController(null, null, null, null, null, properties, null);

        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> controller.downloadApk(account("ROLE_OPERATOR"))).getStatus());
        Files.write(file, "test-apk".getBytes(StandardCharsets.UTF_8));
        assertEquals(Files.size(file),
            controller.downloadApk(account("ROLE_OPERATOR")).getHeaders().getContentLength());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
            () -> controller.downloadApk(account("ROLE_PROVIDER"))).getStatus());
    }

    private static Authentication account(String authority) {
        return new UsernamePasswordAuthenticationToken("employee", "",
            Collections.singletonList(new SimpleGrantedAuthority(authority)));
    }
}
