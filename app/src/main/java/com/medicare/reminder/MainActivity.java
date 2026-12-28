package com.medicare.reminder;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int PICK_PHOTO = 101;
    private static final int TAKE_PHOTO = 102;
    private static final int ASK_NOTIFICATIONS = 103;
    private MedicareDb db;
    private String screen = "welcome", alarmKind = "medicine";
    private long medId = -1, appointmentId = -1;
    private String draftPhoto = "";
    private double draftLat = 3.0738, draftLng = 101.5183; // Default center (Shah Alam)

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new MedicareDb(this);
        Reminders.createChannel(this);
        if (getIntent().getBooleanExtra("open_alarm", false)) {
            alarmKind = "medicine";
            medId = getIntent().getLongExtra("medicine_id", -1);
            show("alarm");
        } else if (getIntent().getBooleanExtra("open_appt_alarm", false)) {
            alarmKind = "appointment";
            appointmentId = getIntent().getLongExtra("appointment_id", -1);
            show("alarm");
        } else if (getIntent().getBooleanExtra("open_appointments", false)) {
            show("appointments");
        } else {
            show("welcome");
        }
    }

    private void show(String target) {
        screen = target;
        if ("welcome".equals(target)) {
            setContentView(R.layout.activity_main);
            findViewById(R.id.btnGetStarted).setOnClickListener(v -> {
                show("dashboard");
                askNotificationPermission();
            });
            return;
        }
        setContentView(R.layout.activity_shell);
        int layout;
        switch (target) {
            case "vault": layout = R.layout.screen_vault; break;
            case "med_form": layout = R.layout.screen_med_form; break;
            case "med_detail": layout = R.layout.screen_med_detail; break;
            case "search": layout = R.layout.screen_search; break;
            case "appointments": layout = R.layout.screen_appointments; break;
            case "appt_form": layout = R.layout.screen_appt_form; break;
            case "appt_detail": layout = R.layout.screen_appt_detail; break;
            case "history": layout = R.layout.screen_history; break;
            case "profile": layout = R.layout.screen_profile; break;
            case "alarm": layout = R.layout.screen_alarm; break;
            default: layout = R.layout.screen_dashboard; screen = "dashboard"; break;
        }
        android.widget.FrameLayout container = findViewById(R.id.contentContainer);
        getLayoutInflater().inflate(layout, container, true);
        bindNavigation();

        // Hide bottom navigation bar on form, search, and alarm screens so nothing requires scrolling
        View bottomNav = (View) findViewById(R.id.navHome).getParent();
        boolean hideNav = "appt_form".equals(screen) || "med_form".equals(screen)
                || "search".equals(screen) || "alarm".equals(screen);
        bottomNav.setVisibility(hideNav ? View.GONE : View.VISIBLE);

        switch (screen) {
            case "dashboard": drawDashboard(); break;
            case "vault": drawVault(); break;
            case "med_form": drawMedForm(); break;
            case "med_detail": drawMedDetail(); break;
            case "search": drawSearch(); break;
            case "appointments": drawAppointments(); break;
            case "appt_form": drawAppointmentForm(); break;
            case "appt_detail": drawAppointmentDetail(); break;
            case "history": drawHistory(); break;
            case "profile": drawProfile(); break;
            case "alarm": drawAlarm(); break;
        }
    }

    private void bindNavigation() {
        int[] ids = {R.id.navHome, R.id.navMeds, R.id.navAppts, R.id.navHistory, R.id.navProfile};
        String[] routes = {"dashboard", "vault", "appointments", "history", "profile"};
        for (int i = 0; i < ids.length; i++) {
            final String route = routes[i];
            TextView tab = findViewById(ids[i]);
            tab.setOnClickListener(v -> show(route));
            boolean selected = screen.equals(route) ||
                    (screen.startsWith("med_") || screen.equals("search") ? route.equals("vault") :
                            (screen.startsWith("appt_") ? route.equals("appointments") : false));
            tab.setTextColor(getColor(selected ? R.color.teal : R.color.gray));
            tab.setTypeface(null, selected ? 1 : 0);
        }
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void onClick(int id, View.OnClickListener listener) { findViewById(id).setOnClickListener(listener); }
    private void text(int id, String value) { ((TextView) findViewById(id)).setText(value); }
    private String value(int id) { return ((EditText) findViewById(id)).getText().toString().trim(); }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
    private boolean missing(String... values) {
        for (String value : values) if (value.trim().isEmpty()) return true;
        return false;
    }
    private String safe(String s) { return s == null || s.trim().isEmpty() ? "Not provided" : s; }

    private void empty(LinearLayout parent, String message) {
        TextView t = new TextView(this);
        t.setText(message); t.setTextSize(15); t.setTextColor(getColor(R.color.gray));
        t.setPadding(dp(16), dp(22), dp(16), dp(22)); t.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10);
        parent.addView(t, lp);
    }

    private LinearLayout card(LinearLayout parent, String title, String detail, View.OnClickListener listener) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(17), dp(16), dp(17), dp(16));
        box.setBackgroundResource(R.drawable.bg_card); box.setElevation(dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10);
        parent.addView(box, lp);
        TextView head = new TextView(this); head.setText(title); head.setTextSize(17);
        head.setTextColor(getColor(R.color.navy)); head.setTypeface(null, 1); box.addView(head);
        TextView body = new TextView(this); body.setText(detail); body.setTextSize(14);
        body.setTextColor(getColor(R.color.gray)); body.setPadding(0, dp(7), 0, 0);
        body.setLineSpacing(dp(3), 1); box.addView(body);
        if (listener != null) { box.setClickable(true); box.setOnClickListener(listener); }
        return box;
    }

    private void smallButton(LinearLayout parent, String label, View.OnClickListener action) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setTextSize(13);
        b.setTextColor(Color.WHITE); b.setBackgroundResource(R.drawable.bg_button_primary);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(43)); lp.topMargin = dp(12);
        parent.addView(b, lp); b.setOnClickListener(action);
    }

    private void drawDashboard() {

        // UPDATED: Load logged-in user's name from AuthSession
        String name = AuthSession.getName(this);

        text(R.id.txtGreeting, "Hello, " + name + " 👋");

        List<MedicareDb.Medicine> meds = db.medicines();
        List<MedicareDb.Appointment> appts = db.appointments();

        text(R.id.txtMedCount, String.valueOf(meds.size()));
        text(R.id.txtApptCount, String.valueOf(appts.size()));

        LinearLayout medList = findViewById(R.id.listToday);

        if (meds.isEmpty()) {
            empty(medList, "No medications yet.");
        }

        int medShown = 0;

        for (MedicareDb.Medicine m : meds) {

            if (medShown >= 2) {
                break;
            }

            String status = db.hasLoggedToday(m.id)
                    ? " · Logged today"
                    : " · Not logged";

            String low = m.stock <= 5
                    ? " · LOW STOCK"
                    : "";

            card(
                    medList,
                    m.name,
                    m.dosage + " · " + m.time + status + low,
                    v -> openMedicine(m.id)
            );

            medShown++;
        }

        LinearLayout upcoming = findViewById(R.id.listUpcoming);

        int shown = 0;
        String today = db.today();

        for (MedicareDb.Appointment a : appts) {

            if (a.date.compareTo(today) >= 0) {

                String location = safe(a.location);

                if (location.length() > 35) {
                    location = location.substring(0, 35) + "...";
                }

                card(
                        upcoming,
                        a.title,
                        "📍 " + location + "\n"
                                + a.date + " · " + a.time,
                        v -> openAppointment(a.id)
                );

                shown++;

                break;
            }
        }

        if (shown == 0) {
            empty(upcoming, "No upcoming appointments.");
        }

        onClick(R.id.btnDashboardAddMed,
                v -> newMedicine(""));

        onClick(R.id.btnDashboardAddAppt,
                v -> newAppointment());

        onClick(R.id.btnViewAllMeds,
                v -> show("vault"));

        onClick(R.id.btnViewAllAppts,
                v -> show("appointments"));
    }

    private void drawVault() {
        List<MedicareDb.Medicine> meds = db.medicines();
        text(R.id.txtVaultCount, meds.size() + " saved medication(s)");
        LinearLayout list = findViewById(R.id.listMeds);
        if (meds.isEmpty()) empty(list, "Your vault is empty. Add a medication to get started.");
        for (MedicareDb.Medicine m : meds) {
            card(list, m.name, m.dosage + " · Daily " + m.time + "\nRemaining: " + m.stock + " pill(s)" + (m.stock <= 5 ? " · Low stock!" : ""), v -> openMedicine(m.id));
        }
        onClick(R.id.btnVaultAdd, v -> newMedicine(""));
        onClick(R.id.btnVaultSearch, v -> show("search"));
    }

    private void newMedicine(String prefill) {
        medId = -1;
        show("med_form");
        ((EditText) findViewById(R.id.editMedName)).setText(prefill);
    }

    private void openMedicine(long id) { medId = id; show("med_detail"); }


    private void drawMedForm() {
        MedicareDb.Medicine existing =
                medId > 0 ? db.medicine(medId) : null;

        draftPhoto = existing != null ? existing.photo : "";

        text(R.id.txtMedFormTitle,
                existing == null ? "Add Medication" : "Edit Medication");

        if (existing != null) {
            ((EditText) findViewById(R.id.editMedName))
                    .setText(existing.name);

            ((EditText) findViewById(R.id.editDosage))
                    .setText(existing.dosage);

            ((EditText) findViewById(R.id.editTime))
                    .setText(existing.time);

            ((EditText) findViewById(R.id.editStock))
                    .setText(String.valueOf(existing.stock));

            ((EditText) findViewById(R.id.editInstructions))
                    .setText(existing.instructions);

            showPhoto(R.id.imgMedPreview, draftPhoto);
        }

        onClick(R.id.btnDosageMinus,
                v -> changeDosage(-1));

        onClick(R.id.btnDosagePlus,
                v -> changeDosage(1));

        onClick(R.id.btnStockMinus,
                v -> changeStock(-1));

        onClick(R.id.btnStockPlus,
                v -> changeStock(1));

        onClick(R.id.editTime,
                v -> timePicker(R.id.editTime));

        onClick(R.id.btnMedGallery, v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);

            intent.setType("image/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);

            intent.addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION |
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            );

            startActivityForResult(intent, PICK_PHOTO);
        });

        onClick(R.id.btnMedCamera, v -> {
            Intent camera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);

            if (camera.resolveActivity(getPackageManager()) != null) {
                startActivityForResult(camera, TAKE_PHOTO);
            } else {
                toast("Camera app is not available");
            }
        });

        onClick(R.id.btnMedSave, v -> {
            String name = value(R.id.editMedName);
            String dosage = value(R.id.editDosage);
            String time = value(R.id.editTime);

            if (missing(name, dosage, time)) {
                toast("Enter name, dosage and time");
                return;
            }

            int stock;

            try {
                stock = Math.max(
                        0,
                        Integer.parseInt(value(R.id.editStock))
                );
            } catch (NumberFormatException e) {
                stock = 0;
            }

            MedicareDb.Medicine m =
                    existing == null
                            ? new MedicareDb.Medicine()
                            : existing;

            m.name = name;
            m.dosage = dosage;
            m.time = time;
            m.stock = stock;
            m.instructions = value(R.id.editInstructions);
            m.photo = draftPhoto;

            long newId = db.saveMedicine(m);

            if (newId > 0) {
                Reminders.scheduleMedicine(this, newId);
                medId = newId;
                toast("Medication saved");
                show("vault");
            } else {
                toast("Could not save medication");
            }
        });

        onClick(R.id.btnMedCancel, v -> show("vault"));
    }

    private void changeDosage(double amount) {
        EditText editDosage = findViewById(R.id.editDosage);

        String current = editDosage.getText()
                .toString()
                .trim()
                .toLowerCase(java.util.Locale.ROOT);

        if (!current.matches("\\d+(\\.\\d+)?\\s+tablets?")) {
            toast("Enter a tablet dosage to use these buttons");
            return;
        }

        double dosage;

        try {
            dosage = Double.parseDouble(current.split("\\s+")[0]);
        } catch (NumberFormatException e) {
            toast("Invalid dosage");
            return;
        }

        if (Double.isNaN(dosage) || Double.isInfinite(dosage)) {
            toast("Invalid dosage");
            return;
        }

        dosage = Math.max(1, dosage + amount);

        String result = java.math.BigDecimal.valueOf(dosage)
                .stripTrailingZeros()
                .toPlainString();

        if (dosage == 1) {
            editDosage.setText(result + " tablet");
        } else {
            editDosage.setText(result + " tablets");
        }
    }

    private void changeStock(int amount) {
        EditText editStock = findViewById(R.id.editStock);

        int stock;

        try {
            stock = Integer.parseInt(
                    editStock.getText().toString().trim()
            );
        } catch (NumberFormatException e) {
            stock = 0;
        }

        long updatedStock = (long) stock + amount;

        stock = (int) Math.max(
                0,
                Math.min(Integer.MAX_VALUE, updatedStock)
        );

        editStock.setText(String.valueOf(stock));
    }


    private void showPhoto(int id, String photo) {
        if (photo == null || photo.isEmpty()) return;
        try { ((ImageView) findViewById(id)).setImageURI(Uri.parse(photo)); }
        catch (Exception e) { ((ImageView) findViewById(id)).setImageResource(R.drawable.ic_medicare); }
    }

    private void drawMedDetail() {
        MedicareDb.Medicine m = db.medicine(medId);
        if (m == null) { show("vault"); return; }
        text(R.id.txtDetailName, m.name);
        text(R.id.txtDetailInfo, "Dosage: " + m.dosage + "\nReminder: " + m.time +
                " (daily)\nPills remaining: " + m.stock +
                (m.stock <= 5 ? "   ⚠ Low stock" : "") +
                "\n\nDoctor instructions:\n" + safe(m.instructions) +
                (db.hasLoggedToday(m.id) ? "\n\nToday's dose already logged." : ""));
        showPhoto(R.id.imgMedDetail, m.photo);
        onClick(R.id.btnDetailTaken, v -> logMedicine(m.id, "Taken", "med_detail"));
        onClick(R.id.btnDetailSkip, v -> logMedicine(m.id, "Skipped", "med_detail"));
        onClick(R.id.btnDetailEdit, v -> show("med_form"));
        onClick(R.id.btnDetailDelete, v -> new AlertDialog.Builder(this)
                .setTitle("Delete medication?").setMessage("Remove this medication and its reminder? Your old intake history will stay.")
                .setNegativeButton("Cancel", null).setPositiveButton("Delete", (dialog, which) -> {
                    Reminders.cancelMedicine(this, m.id); db.deleteMedicine(m.id); show("vault");
                }).show());
        onClick(R.id.btnDetailBack, v -> show("vault"));
    }

    private void logMedicine(long id, String status, String after) {
        if (id <= 0) { toast("Preview mode — add a medication first"); show("profile"); return; }
        boolean saved = db.logDose(id, status);
        toast(saved ? "Dose marked " + status.toLowerCase(Locale.US) : "Dose already logged today");
        if (db.medicine(id) != null && db.medicine(id).stock <= 5 && "Taken".equals(status))
            toast("Low stock — check your medicine supply");
        show(after);
    }

    private final String[][] examples = {
            {"Vitamin C", "Example supplement (no dosage guidance)"},
            {"Paracetamol", "Example medicine (follow clinician or label instructions)"},
            {"Cetirizine", "Example antihistamine (follow clinician or label instructions)"},
            {"Omeprazole", "Example medicine (follow clinician or label instructions)"},
            {"Calcium", "Example supplement (no dosage guidance)"}
    };

    private void drawSearch() {
        EditText search = findViewById(R.id.editSearch);
        fillDirectory("");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { fillDirectory(s.toString()); }
            @Override public void afterTextChanged(Editable s) {}
        });
        onClick(R.id.btnSearchBack, v -> show("vault"));
    }

    // Compact 1-row card per medicine so all 5 items fit on screen with zero vertical scrolling
    private void fillDirectory(String filter) {
        LinearLayout list = findViewById(R.id.listDirectory);
        list.removeAllViews();
        int matches = 0;
        for (String[] ex : examples) {
            if (!ex[0].toLowerCase(Locale.US).contains(filter.toLowerCase(Locale.US))) continue;
            matches++;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(8), dp(12), dp(8));
            row.setBackgroundResource(R.drawable.bg_card);
            row.setElevation(dp(2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(6);
            list.addView(row, lp);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));

            TextView title = new TextView(this);
            title.setText(ex[0]);
            title.setTextSize(15);
            title.setTextColor(getColor(R.color.navy));
            title.setTypeface(null, 1);
            textCol.addView(title);

            TextView desc = new TextView(this);
            desc.setText(ex[1]);
            desc.setTextSize(12);
            desc.setTextColor(getColor(R.color.gray));
            desc.setSingleLine(true);
            textCol.addView(desc);

            row.addView(textCol);

            Button addBtn = new Button(this);
            addBtn.setText("+ Add");
            addBtn.setAllCaps(false);
            addBtn.setTextSize(12);
            addBtn.setTextColor(Color.WHITE);
            addBtn.setBackgroundResource(R.drawable.bg_button_primary);
            addBtn.setPadding(dp(12), 0, dp(12), 0);
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(-2, dp(34));
            btnLp.leftMargin = dp(8);
            row.addView(addBtn, btnLp);
            addBtn.setOnClickListener(v -> newMedicine(ex[0]));
        }
        if (matches == 0) empty(list, "No sample medicines match your search.");
    }

    private void newAppointment() { appointmentId = -1; show("appt_form"); }
    private void openAppointment(long id) { appointmentId = id; show("appt_detail"); }

    private void drawAppointments() {
        List<MedicareDb.Appointment> data = db.appointments();
        LinearLayout list = findViewById(R.id.listAppointments);
        if (data.isEmpty()) empty(list, "No appointments saved. Add your next checkup above.");
        for (MedicareDb.Appointment a : data) {
            card(list, a.title, "📍 " + safe(a.location) + "\n" + a.date + "  •  " + a.time + "  •  " + safe(a.doctor), v -> openAppointment(a.id));
        }
        onClick(R.id.btnAddAppointment, v -> newAppointment());
    }

    private String mapHtml(double lat, double lng, boolean interactive) {
        return "<!DOCTYPE html><html><head>" +
                "<meta name='viewport' content='width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no'/>" +
                "<link rel='stylesheet' href='https://unpkg.com/leaflet@1.9.4/dist/leaflet.css'/>" +
                "<script src='https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'></script>" +
                "<style>html,body,#map{height:100%;margin:0;padding:0;}</style></head><body>" +
                "<div id='map'></div><script>" +
                "var map=L.map('map',{zoomControl:true}).setView([" + lat + "," + lng + "],15);" +
                "L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,attribution:'© OpenStreetMap'}).addTo(map);" +
                "var marker=L.marker([" + lat + "," + lng + "],{draggable:" + interactive + "}).addTo(map);" +
                (interactive ?
                        "function updatePin(la,ln){marker.setLatLng([la,ln]);if(window.AndroidMap){window.AndroidMap.onPinMoved(la,ln);}}" +
                                "map.on('click',function(e){updatePin(e.latlng.lat,e.latlng.lng);});" +
                                "marker.on('dragend',function(e){var p=marker.getLatLng();updatePin(p.lat,p.lng);});" +
                                "function moveMapTo(la,ln){map.setView([la,ln],16);marker.setLatLng([la,ln]);}" : "") +
                "</script></body></html>";
    }

    @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    private void setupMapWebView(WebView webView, double lat, double lng, boolean interactive) {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        webView.setWebViewClient(new WebViewClient());
        webView.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
            }
            return false;
        });
        if (interactive) {
            webView.addJavascriptInterface(new Object() {
                @JavascriptInterface
                public void onPinMoved(double newLat, double newLng) {
                    draftLat = newLat;
                    draftLng = newLng;
                    runOnUiThread(() -> {
                        text(R.id.txtMapCoords, String.format(Locale.US, "📍 Pin selected: %.5f, %.5f", newLat, newLng));
                        reverseGeocode(newLat, newLng);
                    });
                }
            }, "AndroidMap");
        }
        webView.loadDataWithBaseURL("https://unpkg.com", mapHtml(lat, lng, interactive), "text/html", "UTF-8", null);
    }

    private void reverseGeocode(double lat, double lng) {
        new Thread(() -> {
            try {
                Geocoder geocoder = new Geocoder(this, Locale.getDefault());
                List<Address> results = geocoder.getFromLocation(lat, lng, 1);
                if (results != null && !results.isEmpty()) {
                    Address addr = results.get(0);
                    String feature = addr.getFeatureName();
                    String line = addr.getAddressLine(0);
                    String label = (line != null && !line.isEmpty()) ? line : feature;
                    if (label != null && !label.isEmpty()) {
                        runOnUiThread(() -> {
                            EditText locEdit = findViewById(R.id.editLocation);
                            if (locEdit != null) locEdit.setText(label);
                        });
                    }
                }
            } catch (Exception ignored) { }
        }).start();
    }

    private void searchHospitalOnMap(WebView webView, String query) {
        if (query.trim().isEmpty()) {
            toast("Type a hospital or clinic name first");
            return;
        }
        toast("Searching map for " + query + "...");
        new Thread(() -> {
            try {
                Geocoder geocoder = new Geocoder(this, Locale.getDefault());
                List<Address> results = geocoder.getFromLocationName(query, 1);
                if (results != null && !results.isEmpty()) {
                    Address addr = results.get(0);
                    draftLat = addr.getLatitude();
                    draftLng = addr.getLongitude();
                    String fullAddr = addr.getAddressLine(0) != null ? addr.getAddressLine(0) : query;
                    runOnUiThread(() -> {
                        ((EditText) findViewById(R.id.editLocation)).setText(fullAddr);
                        text(R.id.txtMapCoords, String.format(Locale.US, "📍 Found: %.5f, %.5f", draftLat, draftLng));
                        webView.evaluateJavascript("if(typeof moveMapTo==='function'){moveMapTo(" + draftLat + "," + draftLng + ");}", null);
                    });
                } else {
                    runOnUiThread(() -> toast("Location not found on map — try tapping the pin or opening Google Maps"));
                }
            } catch (Exception e) {
                runOnUiThread(() -> toast("Map search unavailable — tap pin directly on map"));
            }
        }).start();
    }

    private void openInGoogleMaps(String locationName, double lat, double lng, boolean navigate) {
        Uri uri;
        String encoded = Uri.encode(locationName == null ? "" : locationName.trim());
        if (navigate) {
            if (lat != 0.0 || lng != 0.0) {
                uri = Uri.parse("google.navigation:q=" + lat + "," + lng);
            } else {
                uri = Uri.parse("google.navigation:q=" + encoded);
            }
        } else {
            if (lat != 0.0 || lng != 0.0) {
                uri = Uri.parse("geo:" + lat + "," + lng + "?q=" + lat + "," + lng + "(" + encoded + ")");
            } else {
                uri = Uri.parse("geo:0,0?q=" + encoded);
            }
        }
        Intent mapIntent = new Intent(Intent.ACTION_VIEW, uri);
        mapIntent.setPackage("com.google.android.apps.maps");
        if (mapIntent.resolveActivity(getPackageManager()) != null) {
            startActivity(mapIntent);
        } else {
            Intent fallback = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=" + encoded));
            startActivity(fallback);
        }
    }


    private void drawAppointmentForm() {

        MedicareDb.Appointment existing =
                appointmentId > 0
                        ? db.appointment(appointmentId)
                        : null;

        text(R.id.txtApptFormTitle,
                existing == null
                        ? "New Appointment"
                        : "Edit Appointment");

        boolean hasSavedPin = existing != null
                && (existing.lat != 0.0 || existing.lng != 0.0);

        draftLat = hasSavedPin ? existing.lat : 3.0738;
        draftLng = hasSavedPin ? existing.lng : 101.5183;

        WebView webMap = findViewById(R.id.webMapPicker);

        setupMapWebView(
                webMap,
                draftLat,
                draftLng,
                true
        );

        if (existing != null) {

            text(R.id.editApptTitle, existing.title);
            text(R.id.editDoctor, existing.doctor);
            text(R.id.editApptDate, existing.date);
            text(R.id.editApptTime, existing.time);
            text(R.id.editLocation, existing.location);
            text(R.id.editPhone, existing.phone);
            text(R.id.editApptNotes, existing.notes);

            if (hasSavedPin) {

                text(R.id.txtMapCoords,
                        String.format(
                                Locale.US,
                                "📍 Saved pin: %.5f, %.5f",
                                existing.lat,
                                existing.lng
                        ));
            } else {
                draftLat = 0.0;
                draftLng = 0.0;
            }

        } else {
            draftLat = 0.0;
            draftLng = 0.0;
        }

        onClick(R.id.editApptTitle,
                v -> selectAppointmentTitle());

        onClick(R.id.btnPreviousAppt,
                v -> selectPreviousAppointment(webMap));

        onClick(R.id.btnSelectSymptoms,
                v -> selectAppointmentSymptoms());

        onClick(R.id.btnSearchMap,
                v -> searchHospitalOnMap(
                        webMap,
                        value(R.id.editLocation)
                ));

        onClick(R.id.btnPickInGoogleMaps,
                v -> openInGoogleMaps(
                        value(R.id.editLocation),
                        draftLat,
                        draftLng,
                        false
                ));

        onClick(R.id.editApptDate,
                v -> datePicker(R.id.editApptDate));

        onClick(R.id.editApptTime,
                v -> timePicker(R.id.editApptTime));

        onClick(R.id.btnSaveAppt, v -> {

            String title = value(R.id.editApptTitle);
            String location = value(R.id.editLocation);
            String date = value(R.id.editApptDate);
            String time = value(R.id.editApptTime);

            if (missing(title, location, date, time)) {

                toast("Enter title, hospital location, date and time");

                return;
            }

            MedicareDb.Appointment a =
                    existing == null
                            ? new MedicareDb.Appointment()
                            : existing;

            a.title = title;
            a.location = location;
            a.lat = draftLat;
            a.lng = draftLng;
            a.date = date;
            a.time = time;
            a.doctor = value(R.id.editDoctor);
            a.phone = value(R.id.editPhone);
            a.notes = value(R.id.editApptNotes);

            long id = db.saveAppointment(a);

            if (id > 0) {

                Reminders.scheduleAppointment(this, id);

                toast("Appointment saved");

                show("appointments");

            } else {

                toast("Could not save appointment");
            }
        });

        onClick(R.id.btnCancelAppt,
                v -> show("appointments"));
    }


    private void selectAppointmentTitle() {

        String[] titles = {
                "Checkup",
                "Follow-up",
                "Blood Test",
                "Dental",
                "Specialist",
                "Vaccination",
                "Physiotherapy",
                "Other"
        };

        new AlertDialog.Builder(this)
                .setTitle("Select Appointment Type")
                .setItems(titles, (dialog, which) -> {

                    if (which == titles.length - 1) {

                        EditText customTitle =
                                new EditText(this);

                        customTitle.setHint("Enter appointment title");
                        customTitle.setSingleLine(true);

                        new AlertDialog.Builder(this)
                                .setTitle("Custom Appointment")
                                .setView(customTitle)
                                .setPositiveButton("Confirm",
                                        (d, w) -> {

                                            String title = customTitle
                                                    .getText()
                                                    .toString()
                                                    .trim();

                                            if (!title.isEmpty()) {

                                                text(R.id.editApptTitle,
                                                        title);
                                            }
                                        })
                                .setNegativeButton("Cancel", null)
                                .show();

                    } else {

                        text(R.id.editApptTitle,
                                titles[which]);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }


    private void selectAppointmentSymptoms() {

        String[] symptoms = {
                "Fever",
                "Headache",
                "Cough",
                "Dizziness",
                "Body Pain",
                "Nausea",
                "Fatigue",
                "Sore Throat",
                "Stomach Pain",
                "Joint Pain"
        };

        boolean[] checked = new boolean[symptoms.length];

        String currentNotes = value(R.id.editApptNotes);

        java.util.ArrayList<String> additionalNotes =
                new java.util.ArrayList<>();

        String[] existingItems = currentNotes.split(",");

        for (String item : existingItems) {

            String clean = item.trim();

            if (clean.isEmpty()) {
                continue;
            }

            boolean matched = false;

            for (int i = 0; i < symptoms.length; i++) {

                if (clean.equalsIgnoreCase(symptoms[i])) {

                    checked[i] = true;
                    matched = true;
                    break;
                }
            }

            if (!matched) {

                additionalNotes.add(clean);
            }
        }

        new AlertDialog.Builder(this)
                .setTitle("Select Symptoms")
                .setMultiChoiceItems(
                        symptoms,
                        checked,
                        (dialog, which, isChecked) -> {

                            checked[which] = isChecked;
                        }
                )
                .setPositiveButton("Confirm", (dialog, which) -> {

                    java.util.ArrayList<String> selected =
                            new java.util.ArrayList<>();

                    for (int i = 0; i < symptoms.length; i++) {

                        if (checked[i]) {

                            selected.add(symptoms[i]);
                        }
                    }

                    selected.addAll(additionalNotes);

                    text(
                            R.id.editApptNotes,
                            android.text.TextUtils.join(
                                    ", ",
                                    selected
                            )
                    );
                })
                .setNegativeButton("Cancel", null)
                .show();
    }


    private void selectPreviousAppointment(WebView webMap) {

        List<MedicareDb.Appointment> history =
                new java.util.ArrayList<>();

        for (MedicareDb.Appointment a : db.appointments()) {

            if (a.date != null
                    && a.date.compareTo(db.today()) <= 0
                    && a.id != appointmentId) {

                history.add(a);
            }
        }

        java.util.Collections.reverse(history);

        if (history.isEmpty()) {

            toast("No previous appointments available");

            return;
        }

        String[] choices = new String[history.size()];

        for (int i = 0; i < history.size(); i++) {

            MedicareDb.Appointment a = history.get(i);

            choices[i] =
                    a.title + "\n"
                            + safe(a.location) + "\n"
                            + safe(a.doctor) + " | " + a.date;
        }

        new AlertDialog.Builder(this)
                .setTitle("Previous Appointments")
                .setItems(choices, (dialog, which) -> {

                    MedicareDb.Appointment selected =
                            history.get(which);

                    text(R.id.editApptTitle,
                            selected.title);

                    text(R.id.editDoctor,
                            selected.doctor);

                    text(R.id.editLocation,
                            selected.location);

                    text(R.id.editPhone,
                            selected.phone);

                    draftLat = selected.lat;
                    draftLng = selected.lng;

                    if (draftLat != 0.0 || draftLng != 0.0) {

                        text(R.id.txtMapCoords,
                                String.format(
                                        Locale.US,
                                        "📍 Saved pin: %.5f, %.5f",
                                        draftLat,
                                        draftLng
                                ));

                        webMap.evaluateJavascript(
                                "if(typeof moveMapTo==='function'){"
                                        + "moveMapTo("
                                        + draftLat + ","
                                        + draftLng + ");}",
                                null
                        );

                    } else {

                        text(R.id.txtMapCoords,
                                "Search location or select map pin");

                        setupMapWebView(
                                webMap,
                                3.0738,
                                101.5183,
                                true
                        );
                    }

                    toast("Previous appointment details imported");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }


    private void drawAppointmentDetail() {
        MedicareDb.Appointment a = db.appointment(appointmentId);
        if (a == null) { show("appointments"); return; }
        text(R.id.txtApptDetailTitle, a.title);
        text(R.id.txtApptDetailBody, "Hospital / Location: " + safe(a.location) +
                "\nDate: " + a.date + "\nTime: " + a.time +
                "\nDoctor: " + safe(a.doctor) +
                "\nPhone: " + safe(a.phone) + "\n\nConsultation Notes:\n" + safe(a.notes));
        View mapBox = findViewById(R.id.boxDetailMap);
        WebView detailMap = findViewById(R.id.webDetailMap);
        if (a.lat != 0.0 || a.lng != 0.0) {
            mapBox.setVisibility(View.VISIBLE);
            setupMapWebView(detailMap, a.lat, a.lng, false);
        } else {
            mapBox.setVisibility(View.GONE);
        }
        onClick(R.id.btnOpenMap, v -> openInGoogleMaps(a.location, a.lat, a.lng, true));
        onClick(R.id.btnEditAppt, v -> show("appt_form"));
        onClick(R.id.btnDeleteAppt, v -> new AlertDialog.Builder(this).setTitle("Delete appointment?")
                .setMessage("This will also cancel its reminder.")
                .setNegativeButton("Cancel", null).setPositiveButton("Delete", (dialog, which) -> {
                    Reminders.cancelAppointment(this, a.id); db.deleteAppointment(a.id); show("appointments");
                }).show());
        onClick(R.id.btnBackAppts, v -> show("appointments"));
    }

    private void drawHistory() {
        List<MedicareDb.DoseLog> logs = db.logs(); int taken = 0, skipped = 0;
        for (MedicareDb.DoseLog log : logs) { if ("Taken".equals(log.status)) taken++; else skipped++; }
        text(R.id.txtTakenCount, taken + "\nTaken"); text(R.id.txtSkippedCount, skipped + "\nSkipped");
        LinearLayout list = findViewById(R.id.listHistory);
        if (logs.isEmpty()) empty(list, "No intake activity yet. Mark a medication as Taken or Skipped to create a record.");
        for (MedicareDb.DoseLog log : logs) card(list, log.name + " — " + log.status, log.timestamp, null);
    }

    private void drawProfile() {
        android.content.SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        String currentName = AuthSession.getName(this);
        ((EditText) findViewById(R.id.editDisplayName)).setText(currentName);

        Switch notifications = findViewById(R.id.switchNotifications);
        notifications.setChecked(preferences.getBoolean("notifications", true));
        notifications.setOnCheckedChangeListener((buttonView, checked) -> {
            preferences.edit().putBoolean("notifications", checked).apply();
            if (checked) { askNotificationPermission(); Reminders.scheduleAll(this); }
            else Reminders.cancelAll(this);
            toast(checked ? "Reminders enabled" : "Reminders disabled");
        });

        onClick(R.id.btnSaveProfile, v -> {
            String name = value(R.id.editDisplayName);
            if (name.isEmpty()) name = "User";
            preferences.edit().putString("name", name).apply();
            AuthSession.login(this, AuthSession.getEmail(this), name);
            toast("Profile saved");
        });

        onClick(R.id.btnTryAlarm, v -> {
            alarmKind = "medicine";
            List<MedicareDb.Medicine> meds = db.medicines();
            medId = meds.isEmpty() ? -1 : meds.get(0).id;
            show("alarm");
        });

        onClick(R.id.btnBackWelcome, v -> show("welcome"));

        View btnLogout = findViewById(R.id.btnLogout);
        if (btnLogout != null) {
            btnLogout.setOnClickListener(v -> {
                AuthSession.logout(this);
                Intent intent = new Intent(this, AuthActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            });
        }
    }

    private void drawAlarm() {
        TextView locView = findViewById(R.id.txtAlarmLocation);
        Button btnTaken = findViewById(R.id.btnAlarmTaken);
        Button btnSnooze = findViewById(R.id.btnAlarmSnooze);
        Button btnSkip = findViewById(R.id.btnAlarmSkip);
        if ("appointment".equals(alarmKind)) {
            MedicareDb.Appointment a = appointmentId > 0 ? db.appointment(appointmentId) : null;
            text(R.id.txtAlarmHeader, "Appointment Reminder");
            text(R.id.txtAlarmName, a == null ? "Hospital Appointment" : a.title);
            text(R.id.txtAlarmDosage, a == null ? "Upcoming checkup" : a.date + "  ·  " + a.time + (a.doctor == null || a.doctor.trim().isEmpty() ? "" : "\nDoctor: " + a.doctor));
            locView.setVisibility(View.VISIBLE);
            locView.setText("📍 Hospital: " + (a == null ? "Not specified" : safe(a.location)));
            btnTaken.setText("🧭 Navigate in Google Maps");
            btnSnooze.setText("View Appointment Details");
            btnSkip.setText("Dismiss Reminder");
            btnTaken.setOnClickListener(v -> {
                if (a != null) openInGoogleMaps(a.location, a.lat, a.lng, true);
                else toast("No hospital location saved");
            });
            btnSnooze.setOnClickListener(v -> {
                if (a != null) openAppointment(a.id);
                else show("appointments");
            });
            btnSkip.setOnClickListener(v -> show("dashboard"));
            return;
        }
        locView.setVisibility(View.GONE);
        text(R.id.txtAlarmHeader, "Medication Alarm");
        MedicareDb.Medicine m = medId > 0 ? db.medicine(medId) : null;
        text(R.id.txtAlarmName, m == null ? "Demo Medication Reminder" : m.name);
        text(R.id.txtAlarmDosage, m == null ? "Example alarm preview" : m.dosage + "  ·  " + m.time);
        btnTaken.setText("✓ I've Taken It");
        btnSnooze.setText("Snooze 10 Minutes");
        btnSkip.setText("Skip Dose");
        onClick(R.id.btnAlarmTaken, v -> logMedicine(medId, "Taken", "dashboard"));
        onClick(R.id.btnAlarmSkip, v -> logMedicine(medId, "Skipped", "dashboard"));
        onClick(R.id.btnAlarmSnooze, v -> {
            if (medId > 0) { Reminders.snooze(this, medId); toast("Reminder snoozed for 10 minutes"); }
            else toast("This is only a reminder preview");
            show("dashboard");
        });
    }

    private void datePicker(int editId) {
        Calendar c = Calendar.getInstance();
        new DatePickerDialog(this, (view, y, m, d) -> text(editId, String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)),
                c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void timePicker(int editId) {
        Calendar c = Calendar.getInstance();
        new TimePickerDialog(this, (view, h, m) -> text(editId, String.format(Locale.US, "%02d:%02d", h, m)),
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show();
    }

    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, ASK_NOTIFICATIONS);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == ASK_NOTIFICATIONS && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED)
            Reminders.scheduleAll(this);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || !"med_form".equals(screen)) return;
        if (requestCode == PICK_PHOTO && data.getData() != null) {
            Uri uri = data.getData();
            try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch (SecurityException ignored) { }
            draftPhoto = uri.toString(); showPhoto(R.id.imgMedPreview, draftPhoto);
        } else if (requestCode == TAKE_PHOTO) {
            Object image = data.getExtras() == null ? null : data.getExtras().get("data");
            if (image instanceof Bitmap) {
                File file = new File(getFilesDir(), "medicine_" + System.currentTimeMillis() + ".jpg");
                try (FileOutputStream stream = new FileOutputStream(file)) {
                    ((Bitmap) image).compress(Bitmap.CompressFormat.JPEG, 88, stream);
                    draftPhoto = Uri.fromFile(file).toString(); showPhoto(R.id.imgMedPreview, draftPhoto);
                } catch (Exception e) { toast("Could not save camera image"); }
            }
        }
    }

    @Override public void onBackPressed() {
        switch (screen) {
            case "welcome": super.onBackPressed(); break;
            case "med_form": case "med_detail": case "search": show("vault"); break;
            case "appt_form": case "appt_detail": show("appointments"); break;
            case "dashboard": show("welcome"); break;
            default: show("dashboard"); break;
        }
    }
}