package com.liskovsoft.smartyoutubetv2.common.proxy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.net.InetSocketAddress;

public class WebProxyDialogTest {
    @Test
    public void testingAnotherProxyUsesTheEnteredEndpointAndDefersDns() {
        java.net.Proxy first = testProxy(Proxy.Type.HTTP, "first.invalid", 8080);
        java.net.Proxy second = testProxy(Proxy.Type.SOCKS, "second.invalid", 1080);
        assertEquals(java.net.Proxy.Type.HTTP, first.type());
        assertEquals(InetSocketAddress.createUnresolved("first.invalid", 8080), first.address());
        assertEquals(java.net.Proxy.Type.SOCKS, second.type());
        assertEquals(InetSocketAddress.createUnresolved("second.invalid", 1080), second.address());
    }

    private static java.net.Proxy testProxy(Proxy.Type type, String host, int port) {
        Proxy input = new Proxy(type, PasswdInetSocketAddress.createUnresolved(host, port, null, null));
        java.net.Proxy route = WebProxyDialog.testClient(input).proxy();
        assertTrue(((InetSocketAddress) route.address()).isUnresolved());
        return route;
    }
}
