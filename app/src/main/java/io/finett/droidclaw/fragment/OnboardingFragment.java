package io.finett.droidclaw.fragment;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;
import java.util.UUID;

import io.finett.droidclaw.R;
import io.finett.droidclaw.adapter.ModelSelectAdapter;
import io.finett.droidclaw.api.LlmApiService;
import io.finett.droidclaw.model.Model;
import io.finett.droidclaw.model.Provider;
import io.finett.droidclaw.util.SettingsManager;

public class OnboardingFragment extends Fragment {
    private static final int ANIMATION_DURATION = 300;
    private static final long AUTO_FETCH_DELAY_MS = 800L;

    private SettingsManager settingsManager;
    private LlmApiService apiService;
    private ViewGroup sectionWelcome;
    private ViewGroup sectionName;
    private ViewGroup sectionProvider;
    private ViewGroup sectionModelSelect;

    private Button btnNext1;
    private Button btnSkip1;

    private TextInputLayout tilName;
    private TextInputEditText etName;
    private Button btnNext2;
    private Button btnSkip2;

    private TextInputLayout tilProviderName;
    private TextInputEditText etProviderName;
    private TextInputLayout tilBaseUrl;
    private TextInputEditText etBaseUrl;
    private TextInputLayout tilApiKey;
    private TextInputEditText etApiKey;
    private TextInputLayout tilApiType;
    private AutoCompleteTextView actvApiType;
    private Button btnNext3;
    private Button btnSkip3;

    private TextView tvModelStatus;
    private TextView tvModelError;
    private Button btnRetryModels;
    private RecyclerView rvModels;
    private ModelSelectAdapter modelAdapter;
    private Button btnBackModels;
    private Button btnGetStarted;

    private int currentSection = 1;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable autoFetchTask;

    /** Models from the last successful fetch; null until one succeeds. */
    private List<Model> fetchedModels;
    /** Credential signature the successful fetch (if any) was made for. */
    private String fetchedSignature;
    /** Credential signature of the in-flight fetch; null when none is running. */
    private String inflightSignature;
    /** Monotonic fetch counter so stale responses are discarded. */
    private int fetchSeq;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_onboarding, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        settingsManager = new SettingsManager(requireContext());
        apiService = new LlmApiService(settingsManager);

        initializeViews(view);
        setupListeners();
        setupApiTypeDropdown();

        onCredentialFieldsChanged();

        showSection(1);
    }

    private void initializeViews(View view) {
        sectionWelcome = view.findViewById(R.id.section_welcome);
        sectionName = view.findViewById(R.id.section_name);
        sectionProvider = view.findViewById(R.id.section_provider);
        sectionModelSelect = view.findViewById(R.id.section_model_select);

        btnNext1 = view.findViewById(R.id.btn_next_1);
        btnSkip1 = view.findViewById(R.id.btn_skip_1);

        tilName = view.findViewById(R.id.til_name);
        etName = view.findViewById(R.id.et_name);
        btnNext2 = view.findViewById(R.id.btn_next_2);
        btnSkip2 = view.findViewById(R.id.btn_skip_2);

        tilProviderName = view.findViewById(R.id.til_provider_name);
        etProviderName = view.findViewById(R.id.et_provider_name);
        tilBaseUrl = view.findViewById(R.id.til_base_url);
        etBaseUrl = view.findViewById(R.id.et_base_url);
        tilApiKey = view.findViewById(R.id.til_api_key);
        etApiKey = view.findViewById(R.id.et_api_key);
        tilApiType = view.findViewById(R.id.til_api_type);
        actvApiType = view.findViewById(R.id.actv_api_type);
        btnNext3 = view.findViewById(R.id.btn_next_3);
        btnSkip3 = view.findViewById(R.id.btn_skip_3);

        tvModelStatus = view.findViewById(R.id.tv_model_status);
        tvModelError = view.findViewById(R.id.tv_model_error);
        btnRetryModels = view.findViewById(R.id.btn_retry_models);
        rvModels = view.findViewById(R.id.rv_models);
        btnBackModels = view.findViewById(R.id.btn_back_models);
        btnGetStarted = view.findViewById(R.id.btn_get_started);

        modelAdapter = new ModelSelectAdapter();
        rvModels.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvModels.setAdapter(modelAdapter);
    }

    private void setupListeners() {
        btnNext1.setOnClickListener(v -> transitionToSection(2));
        btnSkip1.setOnClickListener(v -> skipOnboarding());

        btnNext2.setOnClickListener(v -> {
            if (validateName()) {
                String name = etName.getText().toString().trim();
                settingsManager.setUserName(name);
                transitionToSection(3);
            }
        });
        btnSkip2.setOnClickListener(v -> skipOnboarding());

        etName.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                tilName.setError(null);
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        btnNext3.setOnClickListener(v -> {
            if (validateProvider()) {
                transitionToSection(4);
                refreshModelSection();
            }
        });
        btnSkip3.setOnClickListener(v -> skipOnboarding());

        btnBackModels.setOnClickListener(v -> transitionToSection(3));
        btnRetryModels.setOnClickListener(v -> retryFetch());
        btnGetStarted.setOnClickListener(v -> onSaveModelsClicked());

        modelAdapter.setOnModelSelectedListener((index, model) -> btnGetStarted.setEnabled(true));

        setupErrorClearingListeners();
    }

    private void setupErrorClearingListeners() {
        etProviderName.addTextChangedListener(new SimpleTextWatcher(() ->
            tilProviderName.setError(null)));
        etBaseUrl.addTextChangedListener(new SimpleTextWatcher(() -> {
            tilBaseUrl.setError(null);
            onCredentialFieldsChanged();
        }));
        etApiKey.addTextChangedListener(new SimpleTextWatcher(() -> {
            tilApiKey.setError(null);
            onCredentialFieldsChanged();
        }));
        actvApiType.addTextChangedListener(new SimpleTextWatcher(() -> {
            tilApiType.setError(null);
            onCredentialFieldsChanged();
        }));
    }

    private void setupApiTypeDropdown() {
        String[] apiTypes = new String[]{
            "openai-completions",
            "openai-responses",
            "anthropic"
        };

        ArrayAdapter<String> adapter = new ArrayAdapter<>(
            requireContext(),
            android.R.layout.simple_dropdown_item_1line,
            apiTypes
        );
        actvApiType.setAdapter(adapter);
        actvApiType.setText("openai-completions", false);
    }

    private boolean validateName() {
        String name = etName.getText().toString().trim();
        if (name.isEmpty()) {
            tilName.setError(getString(R.string.onboarding_name_error));
            return false;
        }
        return true;
    }

    private boolean validateProvider() {
        boolean valid = true;

        String providerName = etProviderName.getText().toString().trim();
        if (providerName.isEmpty()) {
            tilProviderName.setError(getString(R.string.validation_required));
            valid = false;
        }

        String baseUrl = etBaseUrl.getText().toString().trim();
        if (baseUrl.isEmpty()) {
            tilBaseUrl.setError(getString(R.string.validation_required));
            valid = false;
        } else if (!isValidUrl(baseUrl)) {
            tilBaseUrl.setError(getString(R.string.validation_invalid_url));
            valid = false;
        }

        String apiKey = etApiKey.getText().toString().trim();
        if (apiKey.isEmpty()) {
            tilApiKey.setError(getString(R.string.validation_required));
            valid = false;
        }

        String apiType = actvApiType.getText().toString().trim();
        if (apiType.isEmpty()) {
            tilApiType.setError(getString(R.string.validation_required));
            valid = false;
        }

        return valid;
    }

    private boolean isValidUrl(String url) {
        return url.startsWith("http://") || url.startsWith("https://");
    }

    // ==================== Model fetching ====================

    /**
     * Signature of the credentials that a fetch was made for, so cached results
     * and in-flight requests can be matched against the current field values.
     * Null while the credentials are incomplete or the URL is invalid.
     */
    private String currentCredentialSignature() {
        String baseUrl = etBaseUrl.getText().toString().trim();
        String apiKey = etApiKey.getText().toString().trim();
        String apiType = actvApiType.getText().toString().trim();
        if (baseUrl.isEmpty() || apiKey.isEmpty() || !isValidUrl(baseUrl)) {
            return null;
        }
        return baseUrl + "\n" + apiKey + "\n" + apiType;
    }

    /** Reacts to Base URL / API key / API type edits: debounce an auto-fetch. */
    private void onCredentialFieldsChanged() {
        handler.removeCallbacks(autoFetchTask);

        String signature = currentCredentialSignature();
        if (signature == null) {
            fetchedModels = null;
            fetchedSignature = null;
            return;
        }

        if (signature.equals(fetchedSignature)) {
            // Cached result still matches the current credentials.
            return;
        }

        // The debounced fetch (or an in-flight one) will update the model list.
        autoFetchTask = this::maybeAutoFetch;
        handler.postDelayed(autoFetchTask, AUTO_FETCH_DELAY_MS);
    }

    private void maybeAutoFetch() {
        String signature = currentCredentialSignature();
        if (signature == null
                || signature.equals(fetchedSignature)
                || signature.equals(inflightSignature)) {
            return;
        }
        startFetch(signature);
    }

    private void retryFetch() {
        String signature = currentCredentialSignature();
        if (signature == null) {
            return;
        }
        fetchedModels = null;
        fetchedSignature = null;
        startFetch(signature);
    }

    private void startFetch(String signature) {
        final int seq = ++fetchSeq;
        inflightSignature = signature;
        showModelFetching();

        apiService.fetchModels(
                etBaseUrl.getText().toString().trim(),
                etApiKey.getText().toString().trim(),
                actvApiType.getText().toString().trim(),
                new LlmApiService.ModelsCallback() {
                    @Override
                    public void onSuccess(List<Model> models) {
                        handleFetchResult(seq, signature, models, null);
                    }

                    @Override
                    public void onError(String error) {
                        handleFetchResult(seq, signature, null, error);
                    }
                });
    }

    private void handleFetchResult(int seq, String signature, List<Model> models, String error) {
        if (!isAdded() || seq != fetchSeq) {
            return;
        }
        inflightSignature = null;

        if (!signature.equals(currentCredentialSignature())) {
            // Credentials changed mid-flight; a newer fetch takes over.
            return;
        }

        if (error != null) {
            fetchedModels = null;
            fetchedSignature = null;
            showModelError(getString(R.string.onboarding_models_fetch_failed, error));
        } else if (models == null || models.isEmpty()) {
            fetchedModels = null;
            fetchedSignature = null;
            showModelError(getString(R.string.onboarding_models_none));
        } else {
            fetchedModels = models;
            fetchedSignature = signature;
            showModelList(models);
        }
    }

    // ==================== Model selection screen ====================

    /** Syncs the model-selection screen with the current fetch state on entry. */
    private void refreshModelSection() {
        String signature = currentCredentialSignature();
        if (signature == null) {
            modelAdapter.submitList(null);
            modelAdapter.setSelectedIndex(-1);
            tvModelStatus.setVisibility(View.VISIBLE);
            tvModelStatus.setText(R.string.onboarding_models_hint);
            tvModelError.setVisibility(View.GONE);
            btnRetryModels.setVisibility(View.GONE);
            rvModels.setVisibility(View.GONE);
            btnGetStarted.setEnabled(false);
            return;
        }

        if (fetchedModels != null && signature.equals(fetchedSignature)) {
            showModelList(fetchedModels);
        } else if (signature.equals(inflightSignature)) {
            showModelFetching();
        } else {
            showModelFetching();
            startFetch(signature);
        }
    }

    private void showModelFetching() {
        tvModelStatus.setVisibility(View.VISIBLE);
        tvModelStatus.setText(R.string.onboarding_models_fetching);
        tvModelError.setVisibility(View.GONE);
        btnRetryModels.setVisibility(View.GONE);
        rvModels.setVisibility(View.GONE);
        btnGetStarted.setEnabled(false);
    }

    private void showModelList(List<Model> models) {
        tvModelStatus.setVisibility(View.VISIBLE);
        tvModelStatus.setText(getResources().getQuantityString(
                R.plurals.onboarding_models_found, models.size(), models.size()));
        tvModelError.setVisibility(View.GONE);
        btnRetryModels.setVisibility(View.GONE);
        rvModels.setVisibility(View.VISIBLE);

        // Keep a selection that is still present; otherwise default to the first model.
        List<Model> previous = modelAdapter.getCurrentList();
        int keep = -1;
        int prevIndex = modelAdapter.getSelectedIndex();
        if (prevIndex >= 0 && prevIndex < previous.size()) {
            Model prev = previous.get(prevIndex);
            for (int i = 0; i < models.size(); i++) {
                if (models.get(i).getId() != null && models.get(i).getId().equals(prev.getId())) {
                    keep = i;
                    break;
                }
            }
        }
        int selected = keep >= 0 ? keep : 0;
        modelAdapter.submitList(models);
        modelAdapter.setSelectedIndex(selected);
        btnGetStarted.setEnabled(!models.isEmpty());
    }

    private void showModelError(String message) {
        tvModelStatus.setVisibility(View.GONE);
        tvModelError.setVisibility(View.VISIBLE);
        tvModelError.setText(message);
        btnRetryModels.setVisibility(View.VISIBLE);
        rvModels.setVisibility(View.GONE);
        btnGetStarted.setEnabled(false);
    }

    private void onSaveModelsClicked() {
        if (fetchedModels == null || fetchedModels.isEmpty()) {
            return;
        }
        int index = modelAdapter.getSelectedIndex();
        if (index < 0 || index >= fetchedModels.size()) {
            return;
        }
        saveProviderAndComplete(fetchedModels, fetchedModels.get(index));
    }

    private void saveProviderAndComplete(List<Model> models, Model selectedModel) {
        String providerId = UUID.randomUUID().toString();
        Provider provider = new Provider();
        provider.setId(providerId);
        provider.setName(etProviderName.getText().toString().trim());
        provider.setBaseUrl(etBaseUrl.getText().toString().trim());
        provider.setApiKey(etApiKey.getText().toString().trim());
        provider.setApi(actvApiType.getText().toString().trim());
        provider.setModels(models);

        settingsManager.addProvider(provider);

        // The default model is the one the user picked on the selection screen.
        settingsManager.setDefaultModel(providerId + "/" + selectedModel.getId());

        settingsManager.setOnboardingCompleted(true);

        navigateToChat();
    }

    private void skipOnboarding() {
        settingsManager.setOnboardingCompleted(true);
        navigateToChat();
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroyView();
    }

    private void navigateToChat() {
        if (getView() != null) {
            Navigation.findNavController(getView()).navigate(R.id.action_onboardingFragment_to_chatFragment);
        }
    }

    private void transitionToSection(int targetSection) {
        if (targetSection == currentSection) {
            return;
        }

        ViewGroup currentView = getSectionView(currentSection);
        ViewGroup targetView = getSectionView(targetSection);

        if (currentView == null || targetView == null) {
            return;
        }

        currentView.animate()
            .alpha(0f)
            .setDuration(ANIMATION_DURATION)
            .setListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    currentView.setVisibility(View.GONE);
                    currentSection = targetSection;

                    targetView.setAlpha(0f);
                    targetView.setVisibility(View.VISIBLE);
                    targetView.animate()
                        .alpha(1f)
                        .setDuration(ANIMATION_DURATION)
                        .setListener(null)
                        .start();
                }
            })
            .start();
    }

    private void showSection(int section) {
        sectionWelcome.setVisibility(section == 1 ? View.VISIBLE : View.GONE);
        sectionName.setVisibility(section == 2 ? View.VISIBLE : View.GONE);
        sectionProvider.setVisibility(section == 3 ? View.VISIBLE : View.GONE);
        sectionModelSelect.setVisibility(section == 4 ? View.VISIBLE : View.GONE);

        sectionWelcome.setAlpha(section == 1 ? 1f : 0f);
        sectionName.setAlpha(section == 2 ? 1f : 0f);
        sectionProvider.setAlpha(section == 3 ? 1f : 0f);
        sectionModelSelect.setAlpha(section == 4 ? 1f : 0f);

        currentSection = section;
    }

    private ViewGroup getSectionView(int section) {
        switch (section) {
            case 1: return sectionWelcome;
            case 2: return sectionName;
            case 3: return sectionProvider;
            case 4: return sectionModelSelect;
            default: return null;
        }
    }

    private static class SimpleTextWatcher implements TextWatcher {
        private final Runnable onChanged;

        SimpleTextWatcher(Runnable onChanged) {
            this.onChanged = onChanged;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
            onChanged.run();
        }

        @Override
        public void afterTextChanged(Editable s) {}
    }
}
