package com.codeforge.codeforge.ui.common

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.codeforge.codeforge.R
import com.codeforge.codeforge.data.remote.isLocalApi
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Android 17 requires an explicit grant to connect to a development server on the LAN. */
abstract class ApiAccessFragment : Fragment() {
    private var pendingAccess: (() -> Unit)? = null
    private val localNetworkPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val action = pendingAccess
            pendingAccess = null
            if (view == null) return@registerForActivityResult
            if (granted) action?.invoke()
            else {
                MaterialAlertDialogBuilder(requireContext())
                    .setMessage(R.string.local_network_denied)
                    .setNegativeButton(R.string.back, null)
                    .setPositiveButton(R.string.android_settings) { _, _ ->
                        startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${requireContext().packageName}"),
                            )
                        )
                    }
                    .show()
            }
        }

    /**
     * Ejecuta [action] o solicita primero el permiso de red local si la versión de Android y el servidor lo
     * requieren.
     */
    protected fun withApiAccess(action: () -> Unit) {
        if (
            Build.VERSION.SDK_INT >= LOCAL_NETWORK_PERMISSION_API &&
                isLocalApi(application.session.baseUrl) &&
                ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.ACCESS_LOCAL_NETWORK,
                ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingAccess = action
            localNetworkPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        } else action()
    }

    /** Descarta la acción de red pendiente para que una respuesta de permisos no use una vista destruida. */
    override fun onDestroyView() {
        pendingAccess = null
        super.onDestroyView()
    }
}

private const val LOCAL_NETWORK_PERMISSION_API = 37
