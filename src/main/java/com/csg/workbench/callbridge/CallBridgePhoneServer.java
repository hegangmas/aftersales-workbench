package com.csg.workbench.callbridge;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.nio.file.Files;
import javax.servlet.ServletContext;
import javax.websocket.server.ServerContainer;
import javax.websocket.server.ServerEndpointConfig;
import org.apache.catalina.Context;
import org.apache.catalina.Wrapper;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.websocket.server.WsSci;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

@Component
public class CallBridgePhoneServer implements ApplicationListener<ApplicationReadyEvent>, org.springframework.beans.factory.DisposableBean {
    private static final Logger log = LoggerFactory.getLogger(CallBridgePhoneServer.class);

    private final CallBridgeProperties properties;
    private final CallBridgeSignalService signals;
    private final CallBridgeRecordingService recordings;
    private final CallBridgeCommandService commands;
    private final PhoneSocketRegistry sockets;
    private final ObjectMapper json;
    private Tomcat tomcat;

    public CallBridgePhoneServer(CallBridgeProperties properties, CallBridgeSignalService signals,
                                 CallBridgeRecordingService recordings, CallBridgeCommandService commands,
                                 PhoneSocketRegistry sockets, ObjectMapper json) {
        this.properties = properties;
        this.signals = signals;
        this.recordings = recordings;
        this.commands = commands;
        this.sockets = sockets;
        this.json = json;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        if (!properties.isEnabled()) {
            log.info("CallBridge phone port disabled");
            return;
        }
        if (tomcat != null) {
            return;
        }
        try {
            signals.markAllOffline();
            File base = Files.createTempDirectory("callbridge-tomcat").toFile();
            File doc = new File(base, "web");
            if (!doc.mkdirs() && !doc.isDirectory()) {
                throw new IllegalStateException("callbridge temp dir");
            }
            Tomcat server = new Tomcat();
            server.setBaseDir(base.getAbsolutePath());
            server.setPort(properties.getPort());
            server.getConnector().setProperty("address", properties.getBindAddress());
            server.getConnector().setMaxPostSize(55 * 1024 * 1024);
            Context context = server.addContext("", doc.getAbsolutePath());
            context.addServletContainerInitializer(new WsSci(), null);
            context.getPipeline().addValve(new CallBridgeApiKeyValve(properties));
            CallBridgePhoneServlet servlet = new CallBridgePhoneServlet(signals, recordings, commands, json, properties);
            Wrapper wrapper = Tomcat.addServlet(context, "callbridge-phone", servlet);
            wrapper.setMultipartConfigElement(CallBridgePhoneServlet.multipartConfig());
            wrapper.setAsyncSupported(true);
            context.addServletMappingDecoded("/ws", "callbridge-phone");
            context.addServletMappingDecoded("/health", "callbridge-phone");
            context.addServletMappingDecoded("/api/upload", "callbridge-phone");
            context.addServletMappingDecoded("/api/devices", "callbridge-phone");
            context.addServletMappingDecoded("/api/status", "callbridge-phone");
            context.addServletMappingDecoded("/dial", "callbridge-phone");
            context.addServletMappingDecoded("/answer", "callbridge-phone");
            context.addServletMappingDecoded("/hangup", "callbridge-phone");
            server.start();
            ServletContext servletContext = context.getServletContext();
            ServerContainer container = (ServerContainer) servletContext.getAttribute(ServerContainer.class.getName());
            if (container == null) {
                throw new IllegalStateException("CallBridge websocket container missing");
            }
            ServerEndpointConfig config = ServerEndpointConfig.Builder.create(PhoneSocketEndpoint.class, "/ws")
                .configurator(new ServerEndpointConfig.Configurator() {
                    @Override
                    public <T> T getEndpointInstance(Class<T> endpointClass) {
                        return endpointClass.cast(new PhoneSocketEndpoint(sockets, signals));
                    }
                }).build();
            container.addEndpoint(config);
            this.tomcat = server;
            log.info("CallBridge phone port listening on {}:{}", properties.getBindAddress(), Integer.valueOf(getPort()));
            if (properties.getApiKey().trim().isEmpty()) {
                if (properties.isAllowAnonymous()) {
                    log.warn("CALLBRIDGE_API_KEY is empty and allow-anonymous=true; CallBridge phone endpoints accept unauthenticated requests (unsafe for public exposure)");
                } else {
                    log.warn("CALLBRIDGE_API_KEY is empty; protected CallBridge phone endpoints (/ws, /api/upload) will reject requests with 401 until configured");
                }
            }
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("CallBridge phone port failed to start", ex);
        }
    }

    public int getPort() {
        if (tomcat == null || tomcat.getConnector() == null) {
            return -1;
        }
        return tomcat.getConnector().getLocalPort();
    }

    @Override
    public void destroy() {
        if (tomcat == null) {
            return;
        }
        try {
            tomcat.stop();
            tomcat.destroy();
        } catch (Exception ex) {
            log.warn("callbridge phone port stop failed: {}", ex.getClass().getSimpleName());
        } finally {
            tomcat = null;
        }
    }
}
