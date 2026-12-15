import java.util.*;
import java.util.regex.*;

/** Pure filtering: never mistake historical DHCP events for this session. */
public final class TransportDiagnostics {
    public static String usb(String dump) {
        StringBuilder out = new StringBuilder();
        String current = dump.split("USB Event Log", 2)[0];
        for (String line : current.split("\\n")) {
            String s = line.trim();
            if (s.matches("(current_functions|current_functions_applied|connected|configured|screen_locked|kernel_state)=.*"))
                out.append(s).append(' ');
        }
        return out.length() == 0 ? "unavailable" : out.toString().trim();
    }
    public static String tether(String dump) {
        StringBuilder out = new StringBuilder();
        String current = dump.split("(?m)^\\s*Log:", 2)[0];
        boolean inState = false;
        for (String line : current.split("\\n")) {
            String s = line.trim();
            if (s.equals("Tether state:")) { inState = true; continue; }
            if (inState && s.equals("Hardware offload:")) break;
            if (inState && (s.startsWith("usb0 ") || s.startsWith("Upstream wanted:") || s.startsWith("Current upstream interface")))
                out.append(s).append("; ");
        }
        return out.length() == 0 ? "unavailable" : out.toString();
    }
    public static String unsafeReason(String summary) {
        if (summary.contains("Upstream wanted: true")) return "unexpected-upstream";
        if (summary.contains("usb0 - TetheredState")) return "unexpected-usb-tethered";
        if (!summary.contains("Upstream wanted: false")) return "diagnostic-unavailable";
        return "";
    }
    public static List<String> tetherEvents(String dump, java.time.LocalDateTime since) {
        List<String> result = new ArrayList<>();
        Pattern stamp = Pattern.compile("^(\\d{4}-\\d\\d-\\d\\dT[0-9:.]+) - (.*)$");
        for (String line : dump.split("\\n")) {
            Matcher m = stamp.matcher(line.trim());
            if (!m.matches()) continue;
            try { if (java.time.LocalDateTime.parse(m.group(1)).isBefore(since)) continue; }
            catch (java.time.format.DateTimeParseException bad) { continue; }
            String event = m.group(2);
            if (!(event.startsWith("USB bcast ") || event.startsWith("startTethering:")
                    || event.startsWith("stopTethering:") || event.startsWith("OBSERVED iface=usb0 ")
                    || event.startsWith("OBSERVED LinkProperties update iface=usb0 "))) continue;
            result.add(line.trim().substring(0, Math.min(line.trim().length(), 600)));
        }
        return result;
    }
    public static List<String> dhcp(String dump, java.time.LocalDateTime since) {
        List<String> result = new ArrayList<>();
        Pattern stamp = Pattern.compile("^(\\d{4}-\\d\\d-\\d\\dT[0-9:.]+) - (.*)$");
        for (String line : dump.split("\\n")) {
            Matcher m = stamp.matcher(line.trim());
            if (!m.matches() || !m.group(2).contains("[usb0.DHCP")) continue;
            try { if (java.time.LocalDateTime.parse(m.group(1)).isBefore(since)) continue; }
            catch (java.time.format.DateTimeParseException bad) { continue; }
            // Keep packet type, IP and timestamp; omit hostnames and hardware identifiers.
            String clean = line.trim().replaceAll("hostname:[^,]*", "hostname:[omitted]")
                .replaceAll("(?i)(clientId:|hwAddr:)\\s*[^, ]+", "$1[omitted]");
            result.add(clean.substring(0, Math.min(clean.length(), 500)));
        }
        return result;
    }
}
