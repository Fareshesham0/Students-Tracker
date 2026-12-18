package rr;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Daily Windows reminder: a scheduled task that runs the app with --notify-check and shows a toast. */
public final class Notifier {
    private Notifier() {}

    public static final String TASK_NAME = "Student Renewal Reminders Daily Notifications";
    public static boolean windows() { return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win"); }

    private record Result(int code, String output) {}

    private static Result run(int timeoutSeconds, String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            p.getOutputStream().close();
            byte[][] outRef = {new byte[0]};
            Thread reader = new Thread(() -> {
                try { outRef[0] = p.getInputStream().readAllBytes(); } catch (IOException ignored) { }
            }, "proc-reader");
            reader.setDaemon(true);
            reader.start();
            if (!p.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                reader.join(500);
                return new Result(-1, "Timed out.");
            }
            reader.join(2000);
            return new Result(p.exitValue(), new String(outRef[0]));
        } catch (IOException | InterruptedException e) { return new Result(-1, String.valueOf(e.getMessage())); }
    }

    /** The program and arguments the daily task should run: {exe, arguments}. */
    public static String[] taskParts() {
        String exe = ProcessHandle.current().info().command().orElse("");
        String name = Paths.get(exe.isEmpty() ? "java" : exe).getFileName().toString().toLowerCase(Locale.ROOT);
        if (!exe.isEmpty() && !name.startsWith("java")) return new String[]{exe, "--notify-check"};
        Path javaw = Paths.get(System.getProperty("java.home"), "bin", windows() ? "javaw.exe" : "java");
        return new String[]{javaw.toString(), "-cp \"" + System.getProperty("java.class.path") + "\" rr.Main --notify-check"};
    }

    public static String taskCommand() {
        String[] p = taskParts();
        return "\"" + p[0] + "\" " + p[1];
    }

    /** Task definition as XML, so folder names with spaces need no command-line quoting. */
    static String taskXml(String exe, String args) {
        LocalDate startDay = java.time.LocalTime.now().isBefore(java.time.LocalTime.of(9, 0)) ? LocalDate.now() : LocalDate.now().plusDays(1);
        String start = startDay + "T09:00:00";
        return "<?xml version=\"1.0\" encoding=\"UTF-16\"?>\n"
            + "<Task version=\"1.2\" xmlns=\"http://schemas.microsoft.com/windows/2004/02/mit/task\">\n"
            + "  <Triggers><CalendarTrigger><StartBoundary>" + start + "</StartBoundary><Enabled>true</Enabled>"
            + "<ScheduleByDay><DaysInterval>1</DaysInterval></ScheduleByDay></CalendarTrigger></Triggers>\n"
            + "  <Principals><Principal id=\"Author\"><LogonType>InteractiveToken</LogonType><RunLevel>LeastPrivilege</RunLevel></Principal></Principals>\n"
            + "  <Settings><MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy><DisallowStartIfOnBatteries>false</DisallowStartIfOnBatteries>"
            + "<StopIfGoingOnBatteries>false</StopIfGoingOnBatteries><StartWhenAvailable>true</StartWhenAvailable>"
            + "<ExecutionTimeLimit>PT5M</ExecutionTimeLimit><Enabled>true</Enabled></Settings>\n"
            + "  <Actions Context=\"Author\"><Exec><Command>" + xmlEsc(exe) + "</Command><Arguments>" + xmlEsc(args) + "</Arguments></Exec></Actions>\n"
            + "</Task>\n";
    }

    public static boolean enabled() {
        return windows() && run(10, "schtasks.exe", "/Query", "/TN", TASK_NAME).code() == 0;
    }

    /** Creates or updates the Windows scheduled task without touching Store. Returns "" on success or an error message. */
    static String createTask() {
        String[] parts = taskParts();
        Path xml = null;
        try {
            xml = Files.createTempFile("renewal_task", ".xml");
            Files.write(xml, ("\uFEFF" + taskXml(parts[0], parts[1])).getBytes(java.nio.charset.StandardCharsets.UTF_16LE));
            Result r = run(20, "schtasks.exe", "/Create", "/TN", TASK_NAME, "/XML", xml.toString(), "/F");
            if (r.code() != 0) return r.output().isBlank() ? "Windows couldn't schedule the daily reminder." : r.output();
            return "";
        } catch (IOException e) {
            return "Windows couldn't schedule the daily reminder: " + e.getMessage();
        } finally {
            if (xml != null) { try { Files.deleteIfExists(xml); } catch (IOException ignored) { } }
        }
    }

    /** Returns an error message, or "" when the task was created. */
    public static String create(Store store) {
        String command = taskCommand();
        String err = createTask();
        if (!err.isEmpty()) return err;
        store.set("notification_task_command", command);
        store.save();
        return "";
    }

    /** If the task was set up by a different copy of the app, point it at this one. */
    public static void sync(Store store) {
        if (!windows()) return;
        if (!store.get("notification_task_command", "").equals(taskCommand())) create(store);
    }

    public static String delete() {
        Result r = run(15, "schtasks.exe", "/Delete", "/TN", TASK_NAME, "/F");
        return r.code() == 0 ? "" : (r.output().isBlank() ? "Windows couldn't remove the daily reminder." : r.output());
    }

    public static boolean toast(String title, String message) {
        if (!windows()) return false;
        String xml = "<toast><visual><binding template='ToastGeneric'><text>" + xmlEsc(title) + "</text><text>" + xmlEsc(message) + "</text></binding></visual></toast>";
        String script = "[Windows.UI.Notifications.ToastNotificationManager,Windows.UI.Notifications,ContentType=WindowsRuntime] > $null; "
            + "[Windows.Data.Xml.Dom.XmlDocument,Windows.Data.Xml.Dom.XmlDocument,ContentType=WindowsRuntime] > $null; "
            + "$xml=New-Object Windows.Data.Xml.Dom.XmlDocument; $xml.LoadXml('" + xml.replace("'", "''") + "'); "
            + "$toast=[Windows.UI.Notifications.ToastNotification]::new($xml); "
            + "[Windows.UI.Notifications.ToastNotificationManager]::CreateToastNotifier('Microsoft.Windows.Explorer').Show($toast)";
        return run(15, "powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", script).code() == 0;
    }

    private static String xmlEsc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    static String dueSummary(int visaDue, int soon, int ready) {
        if (visaDue + soon + ready <= 0) return "";
        List<String> parts = new ArrayList<>();
        if (visaDue > 0) parts.add(visaDue + " visa email reminder(s)");
        if (soon > 0) parts.add(soon + " visa(s) expired or expiring within 30 days");
        if (ready > 0) parts.add(ready + " renewal(s) ready to start");
        return "Due today: " + String.join(", ", parts);
    }

    /** Daily check: notify once per day when visa emails are due, visas are close, or renewals are ready to start. Returns the message shown (or "" if none). */
    public static String runCheck(Store store) {
        if (store.loadFailed) return "";
        String today = LocalDate.now().toString();
        Path stampFile = store.dir.resolve("last_notification_date.txt");
        try {
            if (Files.exists(stampFile) && today.equals(Files.readString(stampFile, java.nio.charset.StandardCharsets.UTF_8).trim())) return "";
        } catch (IOException ignored) { }
        if (today.equals(store.get("last_notification_date", ""))) return "";
        int months = store.reminderMonths(), visaDue = 0, soon = 0, ready = 0;
        LocalDate now = LocalDate.now();
        for (Student s : store.active()) {
            if (Util.emailDue(s, months, now)) visaDue++;
            if (Util.visaSoon(s, now)) soon++;
            if (Util.readyToStart(s, months, now)) ready++;
        }
        String message = dueSummary(visaDue, soon, ready);
        boolean ok = message.isEmpty() || toast("Students Tracker", message);
        if (ok) {
            try {
                Files.createDirectories(store.dir);
                Files.writeString(stampFile, today, java.nio.charset.StandardCharsets.UTF_8);
            } catch (IOException ignored) { }
        }
        return ok ? message : "";
    }
}
