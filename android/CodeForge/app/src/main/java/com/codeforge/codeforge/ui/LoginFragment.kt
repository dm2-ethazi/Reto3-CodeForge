package com.codeforge.codeforge.ui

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
import androidx.navigation.fragment.findNavController
import com.codeforge.codeforge.R
import com.codeforge.codeforge.databinding.FragmentLoginBinding
import kotlinx.coroutines.launch

class LoginFragment : ApiAccessFragment() {
    private var binding: FragmentLoginBinding? = null
    private val model: LoginViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        state: Bundle?,
    ): View = FragmentLoginBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = requireNotNull(binding)
        ui.signIn.setOnClickListener { submit() }
        ui.password.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else false
        }
        ui.settings.setOnClickListener { findNavController().navigate(R.id.settingsFragment) }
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

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}
