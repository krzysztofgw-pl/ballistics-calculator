import Toybox.Activity;
import Toybox.Application;
import Toybox.Communications;
import Toybox.Graphics;
import Toybox.Lang;
import Toybox.Math;
import Toybox.Sensor;
import Toybox.SensorHistory;
import Toybox.System;
import Toybox.Timer;
import Toybox.WatchUi;

// Sends the watch's station pressure (the barometer's own reading, not reduced to sea level)
// to the Ballistics phone app; asked for the heading too, it shows the watch compass and sends both
// when START is pressed with 12 o'clock pointing at the target. The phone opens this app and asks; the app answers each request
// and also sends once on start and whenever START is pressed. It runs only while open and closes
// itself a few seconds after a reading reaches the phone, so it costs no battery in the background.
class PressureApp extends Application.AppBase {
    var pressurePa as Float or Null = null;
    var status as Symbol = :none;
    var closeTimer as Timer.Timer = new Timer.Timer();
    // Garmin Connect may not be ready to relay as the app starts, so a failed send is retried.
    var retryTimer as Timer.Timer = new Timer.Timer();
    var attempts as Number = 0;
    // Display unit, as set by the phone app: "hPa", "mmHg" or "inHg". Readings always travel in Pa.
    var unit as String = "hPa";
    // Asked by the phone for the direction of fire: show the compass and send on START, not by itself.
    var aiming as Boolean = false;
    // The compass page is showing: DOWN opens it, UP goes back to the pressure; the phone's heading request opens it too.
    var compass as Boolean = false;

    function initialize() {
        AppBase.initialize();
    }

    function onStart(state as Dictionary or Null) as Void {
        var stored = Application.Storage.getValue("unit");
        if (stored instanceof String) {
            unit = stored;
        }
        Communications.registerForPhoneAppMessages(method(:onPhoneMessage));
        Sensor.enableSensorEvents(method(:onSensor));
        retryTimer.start(method(:send), 1000, false);
    }

    function onStop(state as Dictionary or Null) as Void {
        closeTimer.stop();
        retryTimer.stop();
        Sensor.enableSensorEvents(null);
    }

    function getInitialView() {
        return [new PressureView(self), new PressureDelegate(self)];
    }

    function onSensor(info as Sensor.Info) as Void {
        pressurePa = read();
        WatchUi.requestUpdate();
    }

    function onPhoneMessage(msg as Communications.PhoneAppMessage) as Void {
        var data = msg.data;
        if (data instanceof Dictionary) {
            var requested = data["unit"];
            if (requested instanceof String && !requested.equals(unit)) {
                unit = requested;
                Application.Storage.setValue("unit", unit);
            }
            if (data["heading"] != null) {
                // The pressure sent on start is ignored by the phone; the next reading waits for START.
                // The phone repeats its request until it has an answer, so only the first one resets.
                if (!aiming) {
                    aiming = true;
                    compass = true;
                    closeTimer.stop();
                    retryTimer.stop();
                    status = :none;
                    WatchUi.requestUpdate();
                }
                return;
            }
        }
        send();
    }

    // The compass heading in whole degrees from north, 0-359, or null without one.
    function heading() as Number or Null {
        var rad = Sensor.getInfo().heading;
        if (rad == null) {
            return null;
        }
        var deg = Math.toDegrees(rad).toNumber() % 360;
        return deg < 0 ? deg + 360 : deg;
    }

    // Smoothed ambient pressure first, then the raw sensor, then the newest history sample.
    function read() as Float or Null {
        var activity = Activity.getActivityInfo();
        if (activity != null && activity.ambientPressure != null) {
            return activity.ambientPressure;
        }
        var info = Sensor.getInfo();
        if (info.pressure != null) {
            return info.pressure;
        }
        var history = SensorHistory.getPressureHistory({ :period => 1, :order => SensorHistory.ORDER_NEWEST_FIRST });
        var sample = history.next();
        if (sample != null) {
            var data = sample.data;
            if (data != null) {
                return data.toFloat();
            }
        }
        return null;
    }

    function send() as Void {
        attempts = 0;
        transmit();
    }

    function transmit() as Void {
        var pa = read();
        pressurePa = pa;
        closeTimer.stop();
        retryTimer.stop();
        if (pa == null) {
            status = :none;
        } else if (!System.getDeviceSettings().phoneConnected) {
            // No phone (stealth mode, Bluetooth off, out of range): show the reading quietly, send nothing.
            status = :offline;
        } else {
            status = :sending;
            attempts += 1;
            var message = { "pa" => pa } as Dictionary<String, Numeric>;
            // The heading goes along whenever there is one; a phone asking only for the pressure ignores it.
            var deg = heading();
            if (deg != null) {
                message["hdg"] = deg;
            }
            Communications.transmit(message, null, new SendListener(self));
        }
        WatchUi.requestUpdate();
    }

    function onSent(ok as Boolean) as Void {
        if (ok) {
            status = :sent;
            closeTimer.start(method(:close), 5000, false);
        } else if (!System.getDeviceSettings().phoneConnected) {
            // The phone went away while sending: not an error, just local now.
            status = :offline;
        } else if (attempts < 6) {
            retryTimer.start(method(:transmit), 2000, false);
        } else {
            status = :failed;
        }
        WatchUi.requestUpdate();
    }

    function showCompass(on as Boolean) as Void {
        if (compass != on) {
            compass = on;
            WatchUi.requestUpdate();
        }
    }

    function close() as Void {
        System.exit();
    }
}

class SendListener extends Communications.ConnectionListener {
    var app as PressureApp;

    function initialize(owner as PressureApp) {
        ConnectionListener.initialize();
        app = owner;
    }

    function onComplete() as Void {
        app.onSent(true);
    }

    function onError() as Void {
        app.onSent(false);
    }
}

class PressureDelegate extends WatchUi.BehaviorDelegate {
    var app as PressureApp;

    function initialize(owner as PressureApp) {
        BehaviorDelegate.initialize();
        app = owner;
    }

    function onSelect() as Boolean {
        app.send();
        return true;
    }

    // DOWN (or a swipe up) opens the compass page.
    function onNextPage() as Boolean {
        app.showCompass(true);
        return true;
    }

    // UP (or a swipe down) goes back to the pressure.
    function onPreviousPage() as Boolean {
        app.showCompass(false);
        return true;
    }
}

class PressureView extends WatchUi.View {
    var app as PressureApp;

    function initialize(owner as PressureApp) {
        View.initialize();
        app = owner;
    }

    function text(id as ResourceId) as String {
        return WatchUi.loadResource(id) as String;
    }

    function onUpdate(dc as Graphics.Dc) as Void {
        var w = dc.getWidth();
        var h = dc.getHeight();
        var center = Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER;
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_BLACK);
        dc.clear();

        // Page dots at the left edge, sized from the small font so they scale with the screen.
        var mark = dc.getFontHeight(Graphics.FONT_XTINY);
        if (app.compass) {
            // Big heading, so it can be read while pointing; the pressure goes with it.
            var deg = app.heading();
            var font = Graphics.FONT_NUMBER_HOT;
            var y = h * 0.40;
            if (deg == null) {
                dc.drawText(w / 2, y, font, "--", center);
            } else {
                // The degree sign as a ring: number fonts may not have the glyph.
                var label = deg.format("%d");
                dc.drawText(w / 2, y, font, label, center);
                var fh = dc.getFontHeight(font);
                var ring = fh / 12 + 1;
                dc.setPenWidth(ring > 4 ? 3 : 2);
                dc.drawCircle(w / 2 + dc.getTextWidthInPixels(label, font) / 2 + ring * 2, y - fh * 0.28, ring);
                dc.setPenWidth(1);
                dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
                dc.drawText(w / 2, h * 0.555, Graphics.FONT_XTINY, cardinal(deg), center);
            }
            dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
            // Same order as the pressure page, a little higher so the turning N clears them when facing south.
            dc.drawText(w / 2, h * 0.78, Graphics.FONT_XTINY, text(Rez.Strings.Aim), center);
            drawStatus(dc, w, h, h * 0.68);
            drawPages(dc, w, h, mark, 1);
            drawDial(dc, w, h, mark, deg);
            return;
        }
        var pa = app.pressurePa;
        if (pa == null) {
            dc.drawText(w / 2, h / 2, Graphics.FONT_MEDIUM, text(Rez.Strings.NoReading), center);
            return;
        }
        var unit = app.unit;
        var value = (pa / 100.0).format("%.1f");
        if (unit.equals("mmHg")) {
            value = (pa / 133.322).format("%.1f");
        } else if (unit.equals("inHg")) {
            value = (pa / 3386.389).format("%.2f");
        } else {
            unit = "hPa";
        }
        // What it is above the figure, the figure, then its unit.
        dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
        dc.drawText(w / 2, h * 0.24, Graphics.FONT_XTINY, text(Rez.Strings.Station), center);
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
        dc.drawText(w / 2, h * 0.42, Graphics.FONT_NUMBER_MEDIUM, value, center);
        dc.drawText(w / 2, h * 0.58, Graphics.FONT_SMALL, unit, center);

        drawStatus(dc, w, h, h * 0.76);
        dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
        dc.drawText(w / 2, h * 0.86, Graphics.FONT_XTINY, text(Rez.Strings.Hint), center);
        drawPages(dc, w, h, mark, 0);
    }

    // Garmin's page indicator: a dot per page on an arc along the bezel at 9 o'clock, between UP and DOWN,
    // the current one filled.
    function drawPages(dc as Graphics.Dc, w as Number, h as Number, mark as Number, current as Number) as Void {
        var r = mark * 0.18 + 1;
        var ring = w / 2 - w * 0.035 - r;
        var step = mark * 1.3 / ring;
        dc.setPenWidth(mark > 30 ? 2 : 1);
        for (var i = 0; i < 2; i++) {
            // Page 0 above 9 o'clock, page 1 below, so DOWN moves down the arc.
            var angle = Math.PI + (i - 0.5) * step;
            var x = w / 2 + ring * Math.cos(angle);
            var y = h / 2 - ring * Math.sin(angle);
            if (i == current) {
                dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
                dc.fillCircle(x, y, r);
            } else {
                dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
                dc.drawCircle(x, y, r);
            }
        }
        dc.setPenWidth(1);
    }

    // Eight-point compass direction for a heading in degrees.
    function cardinal(deg as Number) as String {
        var names = ["N", "NE", "E", "SE", "S", "SW", "W", "NW"];
        return names[((deg + 22) % 360) / 45];
    }

    // The compass dial, kept bare: an orange arrow at 12 o'clock pointing out toward the target, and north,
    // a red tick at the bezel with "N" inside it, turning with the heading. Drawn last, on a black
    // patch, so the N stays readable where it passes over text.
    function drawDial(dc as Graphics.Dc, w as Number, h as Number, mark as Number, deg as Number or Null) as Void {
        var cx = w / 2;
        var cy = h / 2;
        var pen = mark > 30 ? 4 : 3;
        dc.setPenWidth(pen);
        dc.setColor(Graphics.COLOR_ORANGE, Graphics.COLOR_TRANSPARENT);
        // Pointing out at 12 o'clock: toward the target.
        var t = mark * 0.4;
        var tip = h * 0.02;
        dc.fillPolygon([[cx, tip], [cx - t * 0.7, tip + t], [cx + t * 0.7, tip + t]]);
        dc.drawLine(cx, tip + t, cx, h * 0.13);
        if (deg != null) {
            // North sits at -heading from the top, measured clockwise.
            var a = Math.toRadians(-deg);
            var sin = Math.sin(a);
            var cos = Math.cos(a);
            var outer = w * 0.485;
            var inner = w * 0.435;
            dc.setColor(Graphics.COLOR_RED, Graphics.COLOR_TRANSPARENT);
            dc.drawLine(cx + outer * sin, cy - outer * cos, cx + inner * sin, cy - inner * cos);
            var r = w * 0.38;
            var nx = cx + r * sin;
            var ny = cy - r * cos;
            dc.setColor(Graphics.COLOR_BLACK, Graphics.COLOR_TRANSPARENT);
            dc.fillCircle(nx, ny, mark * 0.5);
            dc.setColor(Graphics.COLOR_RED, Graphics.COLOR_TRANSPARENT);
            dc.drawText(nx, ny, Graphics.FONT_TINY, "N", Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
        }
        dc.setPenWidth(1);
    }

    function drawStatus(dc as Graphics.Dc, w as Number, h as Number, y as Numeric) as Void {
        var center = Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER;
        var status = app.status;
        if (status == :sending) {
            dc.setColor(Graphics.COLOR_GREEN, Graphics.COLOR_TRANSPARENT);
            dc.drawText(w / 2, y, Graphics.FONT_XTINY, text(Rez.Strings.Sending), center);
        } else if (status == :sent) {
            dc.setColor(Graphics.COLOR_GREEN, Graphics.COLOR_TRANSPARENT);
            dc.drawText(w / 2, y, Graphics.FONT_XTINY, text(Rez.Strings.Sent), center);
        } else if (status == :failed) {
            dc.setColor(Graphics.COLOR_ORANGE, Graphics.COLOR_TRANSPARENT);
            dc.drawText(w / 2, y, Graphics.FONT_XTINY, text(Rez.Strings.NotSent), center);
        } else if (status == :offline) {
            // A crossed-out phone before the words, in grey: a state, not a fault.
            dc.setColor(Graphics.COLOR_LT_GRAY, Graphics.COLOR_TRANSPARENT);
            var label = text(Rez.Strings.Offline);
            var font = Graphics.FONT_XTINY;
            var s = dc.getFontHeight(font);
            var gap = s / 3;
            var width = s * 0.6 + gap + dc.getTextWidthInPixels(label, font);
            var x = w / 2 - width / 2;
            drawNoPhone(dc, x, y, s);
            dc.drawText(x + s * 0.6 + gap, y, font, label, Graphics.TEXT_JUSTIFY_LEFT | Graphics.TEXT_JUSTIFY_VCENTER);
        }
    }

    // A phone outline [size] tall, its left edge at [x] and centred on [y], struck through.
    function drawNoPhone(dc as Graphics.Dc, x as Numeric, y as Numeric, size as Numeric) as Void {
        var pw = size * 0.6;
        var ph = size * 0.9;
        var top = y - ph / 2;
        dc.setPenWidth(2);
        dc.drawRoundedRectangle(x, top, pw, ph, size / 8);
        dc.drawLine(x + pw * 0.35, top + ph - size / 7, x + pw * 0.65, top + ph - size / 7);
        dc.drawLine(x - size / 10, top - size / 10, x + pw + size / 10, top + ph + size / 10);
        dc.setPenWidth(1);
    }
}
