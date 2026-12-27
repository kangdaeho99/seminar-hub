package com.seminarhub.monitoring.mobile.tcp;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("monitoring.tcp")
public record MonitoringTcpProperties(String address, int port, int reconnectDelaySeconds, int readTimeoutSeconds) {}
