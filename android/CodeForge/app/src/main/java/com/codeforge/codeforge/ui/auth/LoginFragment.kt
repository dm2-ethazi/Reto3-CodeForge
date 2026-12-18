package com.codeforge.codeforge.ui.auth

import android.os.Bundle
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.codeforge.codeforge.R
import com.codeforge.codeforge.databinding.FragmentLoginBinding
import com.codeforge.codeforge.ui.common.ApiAccessFragment
import com.codeforge.codeforge.ui.common.application
import com.codeforge.codeforge.ui.common.navigateWithTransition
import com.codeforge.codeforge.ui.common.resetNavigation
import com.codeforge.codeforge.ui.common.userMessage
import kotlinx.coroutines.launch

/**
 * Pantalla de autenticación con acceso de visitante, configuración y presentación del estado de
 * sesión.
 */
class LoginFragment : ApiAccessFragment() {
    private var binding: FragmentLoginBinding? = null
    private val model: LoginViewModel by viewModels()

    /** Infla el formulario de acceso y conserva su enlace de vistas hasta onDestroyView. */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View = FragmentLoginBinding.inflate(inflater, container, false).also { binding = it }.root

    /**
     * Conecta las acciones de acceso, visitante y configuración y observa el resultado de
     * autenticación.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = requireNotNull(binding)
        ui.serverAddress.text = android.net.Uri.parse(application.session.baseUrl).host
        ui.signIn.setOnClickListener { submit() }
        ui.password.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else false
        }
        ui.settings.setOnClickListener { navigateWithTransition(R.id.settingsFragment) }
        ui.guest.setOnClickListener {
            withApiAccess {
                application.session.clearSession()
                resetNavigation(R.id.yearbookFragment)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    ui.progress.isVisible = state.loading
                    ui.signIn.isEnabled = !state.loading
                    ui.guest.isEnabled = !state.loading
                    ui.settings.isEnabled = !state.loading
                    ui.email.isEnabled = !state.loading
                    ui.password.isEnabled = !state.loading
                    ui.error.isVisible = state.error != null
                    ui.errorText.text = state.error?.userMessage(requireContext())
                    if (state.complete) resetNavigation(R.id.yearbookFragment)
                }
            }
        }
    }

    /**
     * Valida el formulario de credenciales e inicia la autenticación después de comprobar el acceso
     * a la API.
     */
    private fun submit() {
        val ui = binding ?: return
        if (model.state.value.loading) return
        val email = ui.email.text?.toString().orEmpty().trim()
        val password = ui.password.text?.toString().orEmpty()
        ui.emailLayout.error =
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) getString(R.string.email_invalid)
            else null
        ui.passwordLayout.error = if (password.isBlank()) getString(R.string.required) else null
        if (ui.emailLayout.error == null && ui.passwordLayout.error == null)
            withApiAccess {
                ui.password.text?.clear()
                model.login(email, password)
            }
    }

    /** Libera el enlace del formulario al destruirse la vista de acceso. */
    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}
