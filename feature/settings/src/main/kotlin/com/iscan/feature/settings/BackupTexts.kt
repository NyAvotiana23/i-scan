package com.iscan.feature.settings

import androidx.annotation.StringRes
import com.iscan.core.model.BackupError

/** Says what happened, and that the documents of the phone are safe. */
@StringRes
internal fun backupErrorText(error: BackupError): Int =
    when (error) {
        BackupError.NOT_ENOUGH_SPACE -> R.string.settings_backup_error_space
        BackupError.WRITE_FAILED -> R.string.settings_backup_error_write
        BackupError.READ_FAILED -> R.string.settings_backup_error_read
        BackupError.NOT_A_BACKUP -> R.string.settings_backup_error_other_file
        BackupError.DAMAGED -> R.string.settings_backup_error_damaged
        BackupError.TOO_RECENT -> R.string.settings_backup_error_recent
        BackupError.INTERRUPTED -> R.string.settings_backup_error_interrupted
        BackupError.REVERTED -> R.string.settings_backup_error_reverted
        BackupError.NOT_REPLACED -> R.string.settings_backup_error_not_replaced
        BackupError.COPY_LOST -> R.string.settings_backup_error_copy_lost
    }
