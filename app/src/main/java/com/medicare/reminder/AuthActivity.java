package com.medicare.reminder;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class AuthActivity extends Activity {
    private boolean isSignupMode = false;
    private MedicareDb db;

    private TextView tvTitle;
    private EditText etName, etEmail, etPassword;
    private Button btnSubmit, btnToggle;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // If already logged in, skip straight to MainActivity
        if (AuthSession.isLoggedIn(this)) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_auth);
        db = new MedicareDb(this);

        tvTitle = findViewById(R.id.tvAuthTitle);
        etName = findViewById(R.id.etFullName);
        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        btnSubmit = findViewById(R.id.btnAuthSubmit);
        btnToggle = findViewById(R.id.btnToggleMode);

        btnToggle.setOnClickListener(v -> toggleMode());
        btnSubmit.setOnClickListener(v -> handleSubmit());
    }

    private void toggleMode() {
        isSignupMode = !isSignupMode;
        if (isSignupMode) {
            tvTitle.setText("Create Account");
            etName.setVisibility(View.VISIBLE);
            btnSubmit.setText("Sign Up");
            btnToggle.setText("Already have an account? Log In");
        } else {
            tvTitle.setText("Welcome Back");
            etName.setVisibility(View.GONE);
            btnSubmit.setText("Log In");
            btnToggle.setText("Don't have an account? Sign Up");
        }
    }

    private void handleSubmit() {
        String email = etEmail.getText().toString().trim();
        String pass = etPassword.getText().toString();

        if (email.isEmpty() || pass.isEmpty()) {
            Toast.makeText(this, "Please fill in email and password.", Toast.LENGTH_SHORT).show();
            return;
        }

        if (isSignupMode) {
            String name = etName.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(this, "Please enter your full name.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (pass.length() < 6) {
                Toast.makeText(this, "Password must be at least 6 characters.", Toast.LENGTH_SHORT).show();
                return;
            }
            boolean ok = db.registerUser(name, email, pass);
            if (!ok) {
                Toast.makeText(this, "That email is already registered.", Toast.LENGTH_SHORT).show();
                return;
            }
            AuthSession.login(this, email, name);
            Toast.makeText(this, "Account created! Welcome, " + name, Toast.LENGTH_SHORT).show();
        } else {
            if (!db.checkLogin(email, pass)) {
                Toast.makeText(this, "Invalid email or password.", Toast.LENGTH_SHORT).show();
                return;
            }
            String name = db.getUserName(email);
            AuthSession.login(this, email, name);
        }

        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}