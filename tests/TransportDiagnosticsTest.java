import java.time.LocalDateTime;
import java.util.*;

public final class TransportDiagnosticsTest {
    private static void check(boolean value, String why) { if (!value) throw new AssertionError(why); }
    public static void main(String[] args) {
        String usb = "handler={\n current_functions=NCM\n connected=true\n configured=true\n}\nUSB Event Log\n connected=false\n";
        check(TransportDiagnostics.usb(usb).contains("connected=true"), "current USB connection");
        check(!TransportDiagnostics.usb(usb).contains("connected=false"), "exclude USB event history");
        String tether = "Tether state:\n usb0 - LocalHotspotState - lastError = 0\n Upstream wanted: false\n Hardware offload:\n enabled\n Log:\n usb0 - TetheredState\n";
        check(TransportDiagnostics.tether(tether).contains("LocalHotspotState"), "current local-only state");
        check(!TransportDiagnostics.tether(tether).contains("TetheredState"), "exclude historical tether state");
        check(TransportDiagnostics.tether(tether.replace("Upstream wanted: false", "Upstream wanted: true")).contains("Upstream wanted: true"), "detect unexpected upstream state");
        check(TransportDiagnostics.unsafeReason(TransportDiagnostics.tether(tether)).isEmpty(), "local state allowed");
        check(TransportDiagnostics.unsafeReason("unavailable").equals("diagnostic-unavailable"), "unknown state fails closed");
        check(TransportDiagnostics.unsafeReason("usb0 - TetheredState; Upstream wanted: false;").equals("unexpected-usb-tethered"), "reject global USB before upstream appears");
        check(TransportDiagnostics.unsafeReason("Upstream wanted: true;").equals("unexpected-upstream"), "specific upstream reason retained");
        String reconnect = "2026-10-20T20:15:24.791 - USB bcast connected:true configured:false rndis:false ncm:true\n"
            + "2026-10-20T20:15:24.965 - OBSERVED LinkProperties update iface=usb0 state=TETHERED lp={10.55.222.166/24}\n"
            + "2026-10-20T20:13:01.000 - USB bcast stale\n"
            + "2026-10-20T20:15:25.000 - private unrelated data\n";
        List<String> trace = TransportDiagnostics.tetherEvents(reconnect, LocalDateTime.parse("2026-10-20T20:15:00"));
        check(trace.size() == 2 && trace.get(0).contains("configured:false") && trace.get(1).contains("state=TETHERED"), "fresh reconfiguration/state transition retained without unrelated history");
        String events = "2026-10-20T17:00:00.001 - [usb0.DHCP] Starting DHCP server.\n"
            + "2026-10-20T18:00:00.001 - [wlan0.DHCP] unrelated\n"
            + "2026-10-20T18:00:00.002 - [usb0.DHCP] Transmitting DhcpAckPacket with lease clientId: 01AB, hwAddr: aa:bb:cc:dd:ee:ff, netAddr: 10.0.0.2/24, hostname: private-host\n";
        List<String> fresh = TransportDiagnostics.dhcp(events, LocalDateTime.parse("2026-10-20T18:00:00"));
        check(fresh.size() == 1 && fresh.get(0).contains("DhcpAckPacket"), "only fresh USB DHCP event");
        check(!fresh.get(0).contains("private-host") && !fresh.get(0).contains("aa:bb") && !fresh.get(0).contains("01AB"), "omit client identity");
        check(fresh.get(0).contains("10.0.0.2/24"), "retain assigned address");
        check(TransportDiagnostics.usb("unknown").equals("unavailable"), "unavailable rather than false state");
        System.out.println("PASS: USB/tether current-state filtering, fresh DHCP events and identity omission");
    }
}
