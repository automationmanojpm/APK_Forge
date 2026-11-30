package com.delegation.certificatemanagement;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.security.KeyChain;
import android.security.KeyChainAliasCallback;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Toast;

import com.delegation.MainActivity;
import com.delegation.R;
import com.delegation.utils.Utils;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.UnrecoverableKeyException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.Enumeration;

public class CertificateUtil {
    private static final String TAG = "CertificateUtil";
    private static final int DEFAULT_BUFFER_SIZE = 4096;

    public CertificateUtil() {

    }

    /**
     * /**
     * Imports a CA certificate from the given data URI.
     *
     * @param intent Intent that contains the CA data URI.
     */
    public static void importCaCertificateFromIntent(MainActivity activity, Intent intent) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        Uri data = null;
        if (intent != null && (data = intent.getData()) != null) {
            ContentResolver cr = activity.getContentResolver();
            boolean isCaInstalled = false;
            try {
                InputStream certificateInputStream = cr.openInputStream(data);
                DevicePolicyManager devicePolicyManager = Utils.getDpm();
                if (devicePolicyManager != null) {
                    isCaInstalled =
                            installCaCertificate(
                                    certificateInputStream, devicePolicyManager, null);
                } else {
                    Utils.showToast(R.string.device_policy_manager_is_null);
                }
            } catch (FileNotFoundException e) {
                Log.e(TAG, "importCaCertificateFromIntent: ", e);
            }
            Log.e("Onclick", "data: " + data.getPath());
            Utils.showToast(isCaInstalled ? R.string.install_ca_successfully : R.string.install_ca_fail);
        }
    }

    /**
     * @return If the certificate was successfully installed.
     */
    public static boolean installCaCertificate(
            InputStream certificateInputStream, DevicePolicyManager dpm, ComponentName admin) {
        try {
            if (certificateInputStream != null) {
                ByteArrayOutputStream byteBuffer = new ByteArrayOutputStream();
                byte[] buffer = new byte[DEFAULT_BUFFER_SIZE];
                int len = 0;
                while ((len = certificateInputStream.read(buffer)) > 0) {
                    byteBuffer.write(buffer, 0, len);
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    return dpm.installCaCert(admin, byteBuffer.toByteArray());
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "installCaCertificate: ", e);
        }
        return false;
    }

    /**
     * Imports a certificate to the managed profile. If the provided password failed to decrypt the
     * given certificate, shows a try again prompt. Otherwise, shows a prompt for the certificate
     * alias.
     *
     * @param intent   Intent that contains the certificate data uri.
     * @param password The password to decrypt the certificate.
     */
    public static void importKeyCertificateFromIntent(MainActivity activity, Intent intent, String password) {
        importKeyCertificateFromIntent(activity, intent, password, 0 /* first try */);
    }

    /**
     * Imports a certificate to the managed profile. If the provided decryption password is incorrect,
     * shows a try again prompt. Otherwise, shows a prompt for the certificate alias.
     *
     * @param intent   Intent that contains the certificate data uri.
     * @param password The password to decrypt the certificate.
     * @param attempts The number of times user entered incorrect password.
     */
    private static void importKeyCertificateFromIntent(MainActivity activity, Intent intent, String password, int attempts) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        Uri data = null;
        if (intent != null && (data = intent.getData()) != null) {
            // If the password is null, try to decrypt the certificate with an empty password.
            if (password == null) {
                password = "";
            }
            try {
                CertificateUtil.PKCS12ParseInfo parseInfo =
                        CertificateUtil.parsePKCS12Certificate(
                                activity.getContentResolver(), data, password);
                showPromptForKeyCertificateAlias(activity,
                        parseInfo.privateKey, parseInfo.certificate, parseInfo.alias);
            } catch (KeyStoreException
                    | FileNotFoundException
                    | CertificateException
                    | UnrecoverableKeyException
                    | NoSuchAlgorithmException e) {
                Log.e(TAG, "Unable to load key", e);
            } catch (IOException e) {
                showPromptForCertificatePassword(activity, intent, ++attempts);
            } catch (ClassCastException e) {
                Utils.showToast(R.string.not_a_key_certificate);
            }
        }
    }


    /**
     * By enumerating the entries in a pkcs12 cert, find out the first entry that contain both private
     * key and certificate.
     *
     * @param contentResolver
     * @param uri             uri of pkcs12 cert
     * @param password        cert password
     * @return {@link PKCS12ParseInfo} which contains alias, x509 cert and private key, null if no
     * such an entry.
     * @throws KeyStoreException
     * @throws NoSuchAlgorithmException
     * @throws IOException
     * @throws CertificateException
     * @throws UnrecoverableKeyException
     */
    public static PKCS12ParseInfo parsePKCS12Certificate(
            ContentResolver contentResolver, Uri uri, String password)
            throws KeyStoreException, NoSuchAlgorithmException, IOException, CertificateException,
            UnrecoverableKeyException {
        InputStream inputStream = contentResolver.openInputStream(uri);
        KeyStore keystore = KeyStore.getInstance("PKCS12");
        keystore.load(inputStream, password.toCharArray());
        Enumeration<String> aliases = keystore.aliases();
        // Find an entry contains both private key and user cert.
        for (String alias : Collections.list(aliases)) {
            PrivateKey privateKey = (PrivateKey) keystore.getKey(alias, "".toCharArray());
            if (privateKey == null) {
                continue;
            }
            X509Certificate clientCertificate = (X509Certificate) keystore.getCertificate(alias);
            if (clientCertificate == null) {
                continue;
            }
            Log.d(TAG, "parsePKCS12Certificate: " + alias + " is selected");
            return new PKCS12ParseInfo(alias, clientCertificate, privateKey);
        }
        return null;
    }

    /**
     * Shows a prompt to ask for the certificate password. If the certificate password is correct,
     * import the private key and certificate.
     *
     * @param intent   Intent that contains the certificate data uri.
     * @param attempts The number of times user entered incorrect password.
     */
    public static void showPromptForCertificatePassword(MainActivity activity, final Intent intent, final int attempts) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        View passwordInputView =
                activity.getLayoutInflater().inflate(R.layout.certificate_password_prompt, null);
        final EditText input = (EditText) passwordInputView.findViewById(R.id.password_input);
        if (attempts > 1) {
            passwordInputView.findViewById(R.id.incorrect_password).setVisibility(View.VISIBLE);
        }
        new AlertDialog.Builder(activity)
                .setTitle(activity.getResources().getString(R.string.certificate_password_prompt_title))
                .setView(passwordInputView)
                .setPositiveButton(
                        android.R.string.ok,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                String userPassword = input.getText().toString();
                                importKeyCertificateFromIntent(activity, intent, userPassword, attempts);
                                dialog.dismiss();
                            }
                        })
                .setNegativeButton(
                        android.R.string.cancel,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                dialog.cancel();
                            }
                        })
                .show();
    }


    /**
     * Shows a prompt to ask for the certificate alias. This alias will be imported together with the
     * private key and certificate.
     *
     * @param key         The private key of a certificate.
     * @param certificate The certificate will be imported.
     * @param alias       A name that represents the certificate in the profile.
     */
    public static void showPromptForKeyCertificateAlias(MainActivity activity,
                                                        final PrivateKey key, final Certificate certificate, String alias) {
        if (activity == null
                || activity.isFinishing()
                || key == null
                || certificate == null) {
            return;
        }
        View passwordInputView =
                activity.getLayoutInflater().inflate(R.layout.certificate_alias_prompt, null);
        final EditText input = (EditText) passwordInputView.findViewById(R.id.alias_input);
        if (!TextUtils.isEmpty(alias)) {
            input.setText(alias);
            input.selectAll();
        }

        final CheckBox userSelectableCheckbox =
                passwordInputView.findViewById(R.id.alias_user_selectable);
        userSelectableCheckbox.setEnabled(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P);
        userSelectableCheckbox.setChecked(Build.VERSION.SDK_INT < Build.VERSION_CODES.P);

        new AlertDialog.Builder(activity)
                .setTitle(activity.getResources().getString(R.string.certificate_alias_prompt_title))
                .setView(passwordInputView)
                .setPositiveButton(
                        android.R.string.ok,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                String alias = input.getText().toString();
                                boolean isUserSelectable = userSelectableCheckbox.isChecked();
                                if (installKeyPair(key, certificate, alias, isUserSelectable)) {
                                    System.out.println("key pair certificate installed :"+alias);
                                    Utils.showToast(R.string.certificate_added, alias);
                                } else {
                                    Utils.showToast(R.string.certificate_add_failed, alias);
                                    System.out.println("key pair certificate not installed :"+alias);
                                }
                                dialog.dismiss();
                            }
                        })
                .setNegativeButton(
                        android.R.string.cancel,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                dialog.cancel();
                            }
                        })
                .show();
    }

    public static boolean installKeyPair(
            final PrivateKey key, final Certificate cert, final String alias, boolean isUserSelectable) {
        try {
            DevicePolicyManager devicePolicyManager = Utils.getDpm();
            if (devicePolicyManager == null) {
                Utils.showToast(R.string.device_policy_manager_is_null);
                return false;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {

                return devicePolicyManager.installKeyPair(
                        null,
                        key,
                        new Certificate[]{cert},
                        alias,
                        isUserSelectable ? DevicePolicyManager.INSTALLKEY_SET_USER_SELECTABLE : 0);
            } else {
                if (!isUserSelectable) {
                    throw new IllegalArgumentException("Cannot set key as non-user-selectable prior to P");
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    return devicePolicyManager.installKeyPair(null, key, cert, alias);
                }
            }
        } catch (SecurityException e) {
            Log.w(TAG, "Not allowed to install keys", e);
            return false;
        }
        return false;
    }

    /**
     * Selects a private/public key pair to uninstall, using the system dialog to choose an alias.
     *
     * <p>Once the alias is chosen and deleted, a {@link Toast} shows status- success or failure.
     */
    public static void choosePrivateKeyForRemoval(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Log.i(TAG, "choosePrivateKeyForRemoval:");
            KeyChain.choosePrivateKeyAlias(
                    activity,
                    new KeyChainAliasCallback() {
                        @Override
                        public void alias(String alias) {
                            if (alias == null) {
                                // No value was chosen.
                                Log.i(TAG, "choosePrivateKeyForRemoval: No alias:");
                                return;
                            }
                            DevicePolicyManager devicePolicyManager = Utils.getDpm();
                            if (devicePolicyManager == null) {
                                Log.i(TAG, "choosePrivateKeyForRemoval: devicePolicyManager is null");
                                activity.runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                Utils.showToast(R.string.device_policy_manager_is_null);
                                            }
                                        });
                                return;
                            }

                            final boolean removed;
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                                removed = devicePolicyManager.removeKeyPair(null, alias);
                                Log.i(TAG, "choosePrivateKeyForRemoval: removed is " + removed);
                                activity.runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                if (removed) {
                                                    Log.i(TAG, "choosePrivateKeyForRemoval: removed is " + removed);
                                                    Utils.showToast(R.string.remove_keypair_successfully);
                                                } else {
                                                    Log.i(TAG, "choosePrivateKeyForRemoval: removed is " + removed);
                                                    Utils.showToast(R.string.remove_keypair_fail);
                                                }
                                            }
                                        });
                            }
                        }
                    }, /* keyTypes[] */
                    null, /* issuers[] */
                    null, /* uri */
                    null, /* alias */
                    null);
        }
    }


    public static class PKCS12ParseInfo {
        public String alias;
        public X509Certificate certificate;
        public PrivateKey privateKey;

        public PKCS12ParseInfo(String alias, X509Certificate certificate, PrivateKey privateKey) {
            this.alias = alias;
            this.certificate = certificate;
            this.privateKey = privateKey;
        }
    }
}
