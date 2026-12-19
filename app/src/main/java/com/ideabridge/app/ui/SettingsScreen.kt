package com.ideabridge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ideabridge.app.R
import com.ideabridge.app.engine.BackupCrypto

@Composable
fun SettingsScreen(
    lockEnabled: Boolean,
    onToggleLock: (Boolean) -> Unit,
    lastBackupText: String,
    onOpenTrash: () -> Unit,
    /** password == null يعني تصديرًا غير مشفّر. */
    onExport: (uri: Uri, password: String?) -> Unit,
    onExportAborted: () -> Unit,
    onImport: (Uri) -> Unit,
    askImportPassword: Boolean,
    importPasswordWrong: Boolean,
    onImportPassword: (String) -> Unit,
    onImportPasswordCancel: () -> Unit,
    showAdPrivacy: Boolean = false,
    onAdPrivacy: () -> Unit = {},
) {
    var showExportDialog by rememberSaveable { mutableStateOf(false) }
    var encryptedRequested by rememberSaveable { mutableStateOf(false) }
    // كلمة المرور تبقى في الذاكرة فقط (لا في حالة محفوظة) إلى أن يختار المستخدم مكان الملف
    var pendingPassword by remember { mutableStateOf<String?>(null) }

    // CreateDocument وOpenDocument لا يحتاجان أي إذن؛ المستخدم يختار الملف بنفسه
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val encrypted = encryptedRequested
        val password = pendingPassword
        encryptedRequested = false
        pendingPassword = null
        if (uri != null) {
            // لا نكتب أبدًا ملفًا عاديًا إذا طُلب التشفير وضاعت الكلمة (مثلًا بعد تدوير الشاشة)
            if (encrypted && password == null) onExportAborted() else onExport(uri, if (encrypted) password else null)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImport(uri)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.settings_lock_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = lockEnabled, onCheckedChange = onToggleLock)
                }
                Text(stringResource(R.string.settings_lock_body), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.backup_body), style = MaterialTheme.typography.bodyMedium)
                Text(lastBackupText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Button(onClick = { showExportDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.backup_button))
                }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.import_button))
                }
                Text(
                    stringResource(R.string.import_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_trash_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.settings_trash_body), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = onOpenTrash, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_trash_open))
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.privacy_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_ads_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.settings_ads_body), style = MaterialTheme.typography.bodyMedium)
                if (showAdPrivacy) {
                    OutlinedButton(onClick = onAdPrivacy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_ads_privacy_button))
                    }
                }
            }
        }
    }

    if (showExportDialog) {
        ExportDialog(
            onPlain = {
                showExportDialog = false
                encryptedRequested = false
                pendingPassword = null
                exportLauncher.launch("ideabridge-backup.json")
            },
            onEncrypted = { password ->
                showExportDialog = false
                pendingPassword = password
                encryptedRequested = true
                exportLauncher.launch("ideabridge-backup-encrypted.json")
            },
            onDismiss = { showExportDialog = false },
        )
    }
    if (askImportPassword) {
        ImportPasswordDialog(wrong = importPasswordWrong, onConfirm = onImportPassword, onCancel = onImportPasswordCancel)
    }
}

/** اختيار التصدير: عادي، أو مشفّر بكلمة مرور (8 أحرف فأكثر مع تأكيدها). */
@Composable
private fun ExportDialog(onPlain: () -> Unit, onEncrypted: (String) -> Unit, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val valid = password.length >= BackupCrypto.MIN_PASSWORD_LENGTH && password == confirm
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.export_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.export_dialog_body), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.export_password)) },
                    supportingText = { Text(stringResource(R.string.export_password_hint, BackupCrypto.MIN_PASSWORD_LENGTH)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text(stringResource(R.string.export_password_confirm)) },
                    isError = confirm.isNotEmpty() && confirm != password,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.export_password_warning),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onEncrypted(password) }) {
                Text(stringResource(R.string.export_encrypted))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onPlain) { Text(stringResource(R.string.export_plain)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** كلمة مرور ملف مشفّر عند الاستيراد؛ الخطأ يُبقي الحوار مفتوحًا لإعادة المحاولة. */
@Composable
private fun ImportPasswordDialog(wrong: Boolean, onConfirm: (String) -> Unit, onCancel: () -> Unit) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.import_password_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.import_password_body), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.export_password)) },
                    isError = wrong,
                    supportingText = if (wrong) {
                        { Text(stringResource(R.string.import_wrong_password)) }
                    } else null,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = password.isNotEmpty(), onClick = { onConfirm(password); password = "" }) {
                Text(stringResource(R.string.import_unlock))
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}
