package com.example.lostfoundcampus_v2.activities;

import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.config.SupabaseConfig;
import com.example.lostfoundcampus_v2.database.AuthRepository;
import com.example.lostfoundcampus_v2.database.ResultCallback;
import com.example.lostfoundcampus_v2.databinding.ActivityAuthBinding;
import com.example.lostfoundcampus_v2.databinding.ContentForgotPasswordBinding;
import com.example.lostfoundcampus_v2.databinding.ContentLoginBinding;
import com.example.lostfoundcampus_v2.databinding.ContentRegisterBinding;
import com.example.lostfoundcampus_v2.utils.BottomNav;
import com.example.lostfoundcampus_v2.utils.InsetsUtil;
import com.example.lostfoundcampus_v2.utils.UiUtils;
import com.example.lostfoundcampus_v2.utils.Validators;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

/**
 * Activity 1 (lanceur) : accès au compte, en trois volets d'un ViewFlipper.
 * - volet 0 : Connexion
 * - volet 1 : Inscription
 * - volet 2 : Mot de passe oublié (code reçu par e-mail, puis nouveau mot de passe)
 * Une fois connecté, un Intent ouvre HomeActivity.
 */
public class AuthActivity extends AppCompatActivity {

    private static final int PAGE_LOGIN = 0;
    private static final int PAGE_REGISTER = 1;
    private static final int PAGE_FORGOT = 2;

    private ActivityAuthBinding b;
    private ContentLoginBinding login;
    private ContentRegisterBinding register;
    private ContentForgotPasswordBinding forgot;
    private AuthRepository auth;

    /** Mot de passe oublié : e-mail saisi et étape affichée (false = e-mail, true = code). */
    private String forgotEmail = "";
    private boolean forgotStep2;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        auth = AuthRepository.get(this);

        // Une session valide existe déjà : on ouvre directement l'accueil.
        if (auth.isSignedIn()) {
            startActivity(BottomNav.homeIntent(this));
            finish();
            return;
        }

        UiUtils.edgeToEdge(this, true);
        b = ActivityAuthBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        login = b.login;
        register = b.register;
        forgot = b.forgot;

        setUpLogin();
        setUpRegister();
        setUpForgot();

        // « Retour » sur l'inscription ou le mot de passe oublié : revient à la connexion.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (b.flipper.getDisplayedChild() != PAGE_LOGIN) {
                    showPage(PAGE_LOGIN);
                } else {
                    finish();
                }
            }
        });
        UiUtils.showIntentMessage(this, b.getRoot());
    }

    /** Affiche un volet ; la connexion a un fond sombre (icônes de barre d'état claires). */
    private void showPage(int page) {
        b.flipper.setDisplayedChild(page);
        UiUtils.setDarkScreen(this, page == PAGE_LOGIN);
    }

    /** Après connexion, inscription ou nouveau mot de passe : l'accueil devient la racine. */
    private void openHome(@StringRes int message) {
        android.content.Intent intent = BottomNav.homeIntent(this);
        if (message != 0) intent.putExtra(UiUtils.EXTRA_MESSAGE, getString(message));
        startActivity(intent);
        finish();
    }

    // ================================================================== Volet Connexion

    private void setUpLogin() {
        InsetsUtil.applyPadding(login.scroll, true, true, true);
        if (!SupabaseConfig.isConfigured()) {
            showLoginError(getString(R.string.error_config_missing));
            login.btnLogin.setEnabled(false);
        }
        login.btnLogin.setOnClickListener(v -> attemptLogin());
        UiUtils.onKeyboardAction(login.etPassword, EditorInfo.IME_ACTION_DONE, this::attemptLogin);
        login.btnForgot.setOnClickListener(v -> showPage(PAGE_FORGOT));
        login.btnRegister.setOnClickListener(v -> showPage(PAGE_REGISTER));
        login.etEmail.addTextChangedListener(UiUtils.afterTextChanged(s -> login.txtError.setVisibility(View.GONE)));
        login.etPassword.addTextChangedListener(UiUtils.afterTextChanged(s -> login.txtError.setVisibility(View.GONE)));
    }

    private void attemptLogin() {
        String email = UiUtils.text(login.etEmail);
        String password = login.etPassword.getText() == null ? "" : login.etPassword.getText().toString();
        if (email.isEmpty() || password.isEmpty()) {
            showLoginError(getString(R.string.login_error_empty));
            return;
        }
        if (!Validators.isUniversityEmail(email)) {
            showLoginError(getString(R.string.login_error_credentials));
            return;
        }
        setLoginLoading(true);
        auth.signIn(email, password, new ResultCallback<Void>() {
            @Override
            public void onSuccess(Void value) {
                openHome(0);
            }

            @Override
            public void onError(String message) {
                setLoginLoading(false);
                showLoginError(message);
            }
        });
    }

    private void showLoginError(String message) {
        login.txtError.setText(message);
        login.txtError.setVisibility(View.VISIBLE);
    }

    private void setLoginLoading(boolean loading) {
        login.btnLogin.setEnabled(!loading);
        login.btnLogin.setText(loading ? R.string.login_loading : R.string.login_submit);
        login.etEmail.setEnabled(!loading);
        login.etPassword.setEnabled(!loading);
    }

    // ================================================================== Volet Inscription

    private void setUpRegister() {
        InsetsUtil.applyPadding(register.scroll, true, true, true);
        register.header.txtTitle.setText(R.string.register_toolbar);
        register.header.btnBack.setOnClickListener(v -> showPage(PAGE_LOGIN));
        register.btnSignIn.setOnClickListener(v -> showPage(PAGE_LOGIN));
        register.btnSubmit.setOnClickListener(v -> submitRegister());
        UiUtils.onKeyboardAction(register.etConfirm, EditorInfo.IME_ACTION_DONE, this::submitRegister);
        UiUtils.clearErrorOnEdit(register.tilName, register.tilEmail, register.tilPassword, register.tilConfirm);
    }

    private void submitRegister() {
        String name = UiUtils.text(register.etName);
        String email = UiUtils.text(register.etEmail);
        String password = UiUtils.raw(register.tilPassword);
        String confirm = UiUtils.raw(register.tilConfirm);

        // Vérification des champs : la première erreur reçoit le focus.
        TextInputLayout firstError = null;
        if (Validators.isBlank(name)) {
            register.tilName.setError(getString(R.string.error_name_required));
            firstError = register.tilName;
        }
        if (!Validators.isUniversityEmail(email)) {
            register.tilEmail.setError(getString(R.string.error_email_university));
            if (firstError == null) firstError = register.tilEmail;
        }
        if (!Validators.isPasswordLongEnough(this, password)) {
            register.tilPassword.setError(getString(R.string.error_password_short));
            if (firstError == null) firstError = register.tilPassword;
        }
        if (!password.equals(confirm)) {
            register.tilConfirm.setError(getString(R.string.error_password_mismatch));
            if (firstError == null) firstError = register.tilConfirm;
        }
        if (firstError != null) {
            firstError.requestFocus();
            return;
        }

        setRegisterLoading(true);
        auth.signUp(name, email, password, new ResultCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean needsConfirmation) {
                setRegisterLoading(false);
                if (Boolean.TRUE.equals(needsConfirmation)) {
                    new MaterialAlertDialogBuilder(AuthActivity.this)
                            .setTitle(R.string.register_confirm_title)
                            .setMessage(getString(R.string.register_confirm_body, email))
                            .setPositiveButton(R.string.action_ok, (d, w) -> showPage(PAGE_LOGIN))
                            .setCancelable(false)
                            .show();
                } else {
                    openHome(R.string.register_success);
                }
            }

            @Override
            public void onError(String message) {
                setRegisterLoading(false);
                if (message.equals(getString(R.string.error_email_university))
                        || message.equals(getString(R.string.error_user_exists))) {
                    register.tilEmail.setError(message);
                    register.tilEmail.requestFocus();
                } else if (message.equals(getString(R.string.error_password_short))) {
                    register.tilPassword.setError(message);
                } else {
                    UiUtils.snack(b.getRoot(), message);
                }
            }
        });
    }

    private void setRegisterLoading(boolean loading) {
        register.btnSubmit.setEnabled(!loading);
        register.btnSubmit.setText(loading ? R.string.register_loading : R.string.register_submit);
    }

    // ================================================================== Volet Mot de passe oublié

    private void setUpForgot() {
        InsetsUtil.applyPadding(forgot.scroll, true, true, true);
        forgot.header.txtTitle.setText(R.string.forgot_toolbar);
        forgot.header.btnBack.setOnClickListener(v -> showPage(PAGE_LOGIN));
        forgot.btnSend.setOnClickListener(v -> sendCode(false));
        forgot.btnResend.setOnClickListener(v -> sendCode(true));
        forgot.btnReset.setOnClickListener(v -> resetPassword());
        UiUtils.onKeyboardAction(forgot.etEmail, EditorInfo.IME_ACTION_DONE, () -> sendCode(false));
        UiUtils.onKeyboardAction(forgot.etConfirmPassword, EditorInfo.IME_ACTION_DONE, this::resetPassword);
        UiUtils.clearErrorOnEdit(forgot.tilEmail, forgot.tilCode, forgot.tilNewPassword, forgot.tilConfirmPassword);
        showForgotStep();
    }

    /** Étape 1 : saisie de l'e-mail ; étape 2 : code + nouveau mot de passe. */
    private void showForgotStep() {
        forgot.groupForm.setVisibility(forgotStep2 ? View.GONE : View.VISIBLE);
        forgot.groupCode.setVisibility(forgotStep2 ? View.VISIBLE : View.GONE);
        if (forgotStep2) forgot.txtCodeBody.setText(getString(R.string.forgot_code_body, forgotEmail));
    }

    private void sendCode(boolean resend) {
        if (!resend) forgotEmail = UiUtils.text(forgot.etEmail);
        if (!Validators.isUniversityEmail(forgotEmail)) {
            forgot.tilEmail.setError(getString(R.string.error_email_university));
            forgot.tilEmail.requestFocus();
            return;
        }
        View button = resend ? forgot.btnResend : forgot.btnSend;
        button.setEnabled(false);
        if (!resend) forgot.btnSend.setText(R.string.forgot_loading);
        auth.sendRecoveryCode(forgotEmail, new ResultCallback<Void>() {
            @Override
            public void onSuccess(Void value) {
                button.setEnabled(true);
                forgot.btnSend.setText(R.string.forgot_submit);
                forgotStep2 = true;
                showForgotStep();
                if (resend) UiUtils.snack(b.getRoot(), getString(R.string.forgot_code_resent));
                forgot.etCode.requestFocus();
            }

            @Override
            public void onError(String message) {
                button.setEnabled(true);
                forgot.btnSend.setText(R.string.forgot_submit);
                UiUtils.snack(b.getRoot(), message);
            }
        });
    }

    private void resetPassword() {
        String code = UiUtils.text(forgot.etCode);
        String password = UiUtils.raw(forgot.tilNewPassword);
        String confirm = UiUtils.raw(forgot.tilConfirmPassword);
        TextInputLayout firstError = null;
        if (code.length() < 6) {
            forgot.tilCode.setError(getString(R.string.error_code_required));
            firstError = forgot.tilCode;
        }
        if (!Validators.isPasswordLongEnough(this, password)) {
            forgot.tilNewPassword.setError(getString(R.string.error_password_short));
            if (firstError == null) firstError = forgot.tilNewPassword;
        }
        if (!password.equals(confirm)) {
            forgot.tilConfirmPassword.setError(getString(R.string.error_password_mismatch));
            if (firstError == null) firstError = forgot.tilConfirmPassword;
        }
        if (firstError != null) {
            firstError.requestFocus();
            return;
        }
        forgot.btnReset.setEnabled(false);
        forgot.btnReset.setText(R.string.forgot_reset_loading);
        auth.resetPassword(forgotEmail, code, password, new ResultCallback<Void>() {
            @Override
            public void onSuccess(Void value) {
                openHome(R.string.forgot_reset_done);
            }

            @Override
            public void onError(String message) {
                forgot.btnReset.setEnabled(true);
                forgot.btnReset.setText(R.string.forgot_reset_submit);
                if (message.equals(getString(R.string.error_code_invalid))) {
                    forgot.tilCode.setError(message);
                } else if (message.equals(getString(R.string.error_password_short))) {
                    forgot.tilNewPassword.setError(message);
                } else {
                    UiUtils.snack(b.getRoot(), message);
                }
            }
        });
    }
}
