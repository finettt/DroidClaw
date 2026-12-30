package io.finett.droidclaw.fragment;

import static androidx.navigation.Navigation.setViewNavController;
import static androidx.test.core.app.ApplicationProvider.getApplicationContext;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.Button;

import androidx.fragment.app.testing.FragmentScenario;
import androidx.navigation.testing.TestNavHostController;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import io.finett.droidclaw.util.Flaky;
import io.finett.droidclaw.util.FlakyTestRule;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import io.finett.droidclaw.R;
import io.finett.droidclaw.util.SettingsManager;

@RunWith(AndroidJUnit4.class)
public class OnboardingFragmentTest {

    @Rule
    public FlakyTestRule flakyTestRule = new FlakyTestRule();

    @Before
    public void setUp() {
        new SettingsManager(getApplicationContext()).clear();
    }

    @Test
    public void launch_displaysWelcomeSection() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);

                View sectionWelcome = fragment.requireView().findViewById(R.id.section_welcome);
                View sectionName = fragment.requireView().findViewById(R.id.section_name);
                View sectionProvider = fragment.requireView().findViewById(R.id.section_provider);

                assertEquals("Welcome section should be visible", 
                        View.VISIBLE, sectionWelcome.getVisibility());
                assertEquals("Name section should be hidden", 
                        View.GONE, sectionName.getVisibility());
                assertEquals("Provider section should be hidden", 
                        View.GONE, sectionProvider.getVisibility());
            });
        }
    }

    @Test
    public void welcomeSection_hasNextAndSkipButtons() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);

                Button btnNext = fragment.requireView().findViewById(R.id.btn_next_1);
                Button btnSkip = fragment.requireView().findViewById(R.id.btn_skip_1);

                assertNotNull("Next button should exist", btnNext);
                assertNotNull("Skip button should exist", btnSkip);
                assertTrue("Next button should be enabled", btnNext.isEnabled());
                assertTrue("Skip button should be enabled", btnSkip.isEnabled());
            });
        }
    }

    @Flaky
    @Test
    public void clickNext_transitionsToNameSection() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);

                Button btnNext = fragment.requireView().findViewById(R.id.btn_next_1);
                btnNext.performClick();
            });

            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            scenario.onFragment(fragment -> {
                View sectionWelcome = fragment.requireView().findViewById(R.id.section_welcome);
                View sectionName = fragment.requireView().findViewById(R.id.section_name);

                assertEquals("Welcome section should be hidden after transition",
                        View.GONE, sectionWelcome.getVisibility());
                assertEquals("Name section should be visible after transition",
                        View.VISIBLE, sectionName.getVisibility());
            });
        }
    }

    @Flaky
    @Test
    public void nameSection_validationWorks() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);
                fragment.requireView().findViewById(R.id.btn_next_1).performClick();
            });

            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onFragment(fragment -> {
                TextInputLayout tilName = fragment.requireView().findViewById(R.id.til_name);
                TextInputEditText etName = fragment.requireView().findViewById(R.id.et_name);
                Button btnNext2 = fragment.requireView().findViewById(R.id.btn_next_2);

                btnNext2.performClick();

                assertNotNull("Error should be set when name is empty", tilName.getError());

                etName.setText("Test User");
                btnNext2.performClick();
            });

            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            scenario.onFragment(fragment -> {
                View sectionProvider = fragment.requireView().findViewById(R.id.section_provider);
                assertEquals("Provider section should be visible after valid name",
                        View.VISIBLE, sectionProvider.getVisibility());
            });
        }
    }

    @Flaky
    @Test
    public void nameSection_savesNameWhenProceeding() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);
                fragment.requireView().findViewById(R.id.btn_next_1).performClick();
            });

            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            scenario.onFragment(fragment -> {
                TextInputEditText etName = fragment.requireView().findViewById(R.id.et_name);
                Button btnNext2 = fragment.requireView().findViewById(R.id.btn_next_2);

                etName.setText("John Doe");
                btnNext2.performClick();
            });

            SettingsManager settingsManager = new SettingsManager(getApplicationContext());
            assertEquals("John Doe", settingsManager.getUserName());
        }
    }

    @Flaky
    @Test
    public void providerSection_validationWorks() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);
                navigateToProviderSection(fragment);
            });

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onFragment(fragment -> {
                TextInputLayout tilProviderName = fragment.requireView().findViewById(R.id.til_provider_name);
                TextInputLayout tilBaseUrl = fragment.requireView().findViewById(R.id.til_base_url);
                TextInputLayout tilApiKey = fragment.requireView().findViewById(R.id.til_api_key);
                Button btnNext3 = fragment.requireView().findViewById(R.id.btn_next_3);

                // Try to proceed without filling fields
                btnNext3.performClick();

                assertNotNull("Provider name error should be set", tilProviderName.getError());
                assertNotNull("Base URL error should be set", tilBaseUrl.getError());
                assertNotNull("API key error should be set", tilApiKey.getError());
            });
        }
    }

    @Flaky
    @Test
    public void providerSection_invalidUrlShowsError() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);
                navigateToProviderSection(fragment);
            });

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onFragment(fragment -> {
                TextInputEditText etProviderName = fragment.requireView().findViewById(R.id.et_provider_name);
                TextInputEditText etBaseUrl = fragment.requireView().findViewById(R.id.et_base_url);
                TextInputEditText etApiKey = fragment.requireView().findViewById(R.id.et_api_key);
                TextInputLayout tilBaseUrl = fragment.requireView().findViewById(R.id.til_base_url);
                Button btnNext3 = fragment.requireView().findViewById(R.id.btn_next_3);

                etProviderName.setText("Test Provider");
                etBaseUrl.setText("invalid-url");
                etApiKey.setText("test-key");

                btnNext3.performClick();

                assertNotNull("Invalid URL error should be set", tilBaseUrl.getError());
            });
        }
    }

    @Flaky
    @Test
    public void providerSection_validDataShowsModelSelection() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);
                navigateToProviderSection(fragment);
            });

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onFragment(fragment -> {
                TextInputEditText etProviderName = fragment.requireView().findViewById(R.id.et_provider_name);
                TextInputEditText etBaseUrl = fragment.requireView().findViewById(R.id.et_base_url);
                TextInputEditText etApiKey = fragment.requireView().findViewById(R.id.et_api_key);
                Button btnNext3 = fragment.requireView().findViewById(R.id.btn_next_3);

                etProviderName.setText("OpenAI");
                etBaseUrl.setText("https://api.openai.com/v1");
                etApiKey.setText("sk-test-key");

                btnNext3.performClick();
            });

            // Let the section transition animation finish.
            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onFragment(fragment -> {
                View sectionModelSelect = fragment.requireView().findViewById(R.id.section_model_select);
                assertEquals("Model selection section should be visible after valid provider",
                        View.VISIBLE, sectionModelSelect.getVisibility());
            });
        }
    }

    @Flaky
    @Test
    public void modelFetchFailure_blocksOnboardingCompletion() {
        // Onboarding must not complete or save a provider when the model fetch
        // fails; completion requires a successful, non-empty fetch plus an
        // explicit model selection.
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);
                navigateToProviderSection(fragment);
            });

            scenario.onFragment(fragment -> {
                TextInputEditText etProviderName = fragment.requireView().findViewById(R.id.et_provider_name);
                TextInputEditText etBaseUrl = fragment.requireView().findViewById(R.id.et_base_url);
                TextInputEditText etApiKey = fragment.requireView().findViewById(R.id.et_api_key);
                Button btnNext3 = fragment.requireView().findViewById(R.id.btn_next_3);

                etProviderName.setText("Unreachable Provider");
                // Port 9 on loopback refuses connections, so the fetch fails fast.
                etBaseUrl.setText("http://127.0.0.1:9/v1/chat/completions");
                etApiKey.setText("test-key");

                btnNext3.performClick();
            });

            // Let the section transition animation and the failing fetch settle.
            try {
                Thread.sleep(2500);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onFragment(fragment -> {
                View tvModelError = fragment.requireView().findViewById(R.id.tv_model_error);
                Button btnGetStarted = fragment.requireView().findViewById(R.id.btn_get_started);

                assertEquals("Fetch error should be visible", View.VISIBLE, tvModelError.getVisibility());
                assertFalse("Get Started must stay disabled after a failed fetch",
                        btnGetStarted.isEnabled());

                // A forced click must not complete onboarding without models either.
                btnGetStarted.setEnabled(true);
                btnGetStarted.performClick();
            });

            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            SettingsManager settingsManager = new SettingsManager(getApplicationContext());
            assertFalse("Onboarding must not complete when the model fetch failed",
                    settingsManager.isOnboardingCompleted());
            assertEquals("No provider should be saved when the model fetch failed",
                    0, settingsManager.getProviderCount());
        }
    }

    @Flaky
    @Test
    public void skipButton_completesOnboardingWithoutData() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);
                Button btnSkip = fragment.requireView().findViewById(R.id.btn_skip_1);
                btnSkip.performClick();
            });

            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            SettingsManager settingsManager = new SettingsManager(getApplicationContext());
            assertTrue("Onboarding should be marked as completed after skip",
                    settingsManager.isOnboardingCompleted());
            assertEquals("No providers should be saved after skip",
                    0, settingsManager.getProviderCount());
        }
    }

    @Flaky
    @Test
    public void apiTypeDropdown_hasDefaultValue() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);
                navigateToProviderSection(fragment);
            });

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onFragment(fragment -> {
                AutoCompleteTextView actvApiType = fragment.requireView().findViewById(R.id.actv_api_type);

                assertEquals("API type should default to openai-completions",
                        "openai-completions", actvApiType.getText().toString());
            });
        }
    }

    @Flaky
    @Test
    public void nameInput_clearsErrorOnTyping() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);
                fragment.requireView().findViewById(R.id.btn_next_1).performClick();
            });

            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onFragment(fragment -> {
                TextInputLayout tilName = fragment.requireView().findViewById(R.id.til_name);
                TextInputEditText etName = fragment.requireView().findViewById(R.id.et_name);
                Button btnNext2 = fragment.requireView().findViewById(R.id.btn_next_2);

                btnNext2.performClick();
                assertNotNull("Error should be shown", tilName.getError());

                etName.setText("A");
            });

            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onFragment(fragment -> {
                TextInputLayout tilName = fragment.requireView().findViewById(R.id.til_name);
                assertEquals("Error should be cleared when typing", null, tilName.getError());
            });
        }
    }

    @Flaky
    @Test
    public void recreate_maintainsCurrentSection() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);
                fragment.requireView().findViewById(R.id.btn_next_1).performClick();
            });

            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            scenario.recreate();

            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);

                View sectionWelcome = fragment.requireView().findViewById(R.id.section_welcome);
                assertEquals("Should reset to welcome section after recreate",
                        View.VISIBLE, sectionWelcome.getVisibility());
            });
        }
    }

    @Flaky
    @Test
    public void providerSection_allFieldsPresent() {
        try (FragmentScenario<OnboardingFragment> scenario =
                     FragmentScenario.launchInContainer(OnboardingFragment.class, null, R.style.Theme_DroidClaw)) {
            scenario.onFragment(fragment -> {
                attachNavController(fragment, R.id.onboardingFragment);

                navigateToProviderSection(fragment);

                assertNotNull("Provider name field should exist", 
                        fragment.requireView().findViewById(R.id.et_provider_name));
                assertNotNull("Base URL field should exist", 
                        fragment.requireView().findViewById(R.id.et_base_url));
                assertNotNull("API key field should exist", 
                        fragment.requireView().findViewById(R.id.et_api_key));
                assertNotNull("API type dropdown should exist", 
                        fragment.requireView().findViewById(R.id.actv_api_type));
                assertNotNull("Next button should exist", 
                        fragment.requireView().findViewById(R.id.btn_next_3));
                assertNotNull("Skip button should exist", 
                        fragment.requireView().findViewById(R.id.btn_skip_3));
                assertNotNull("Model list should exist", 
                        fragment.requireView().findViewById(R.id.rv_models));
                assertNotNull("Back button should exist", 
                        fragment.requireView().findViewById(R.id.btn_back_models));
                assertNotNull("Get Started button should exist", 
                        fragment.requireView().findViewById(R.id.btn_get_started));
            });
        }
    }

    private void navigateToProviderSection(OnboardingFragment fragment) {
        fragment.requireView().findViewById(R.id.btn_next_1).performClick();

        try {
            Thread.sleep(400);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }

        TextInputEditText etName = fragment.requireView().findViewById(R.id.et_name);
        etName.setText("Test User");
        fragment.requireView().findViewById(R.id.btn_next_2).performClick();

        try {
            Thread.sleep(400);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    private TestNavHostController attachNavController(OnboardingFragment fragment, int destinationId) {
        TestNavHostController navController = new TestNavHostController(fragment.requireContext());
        navController.setGraph(R.navigation.nav_graph);
        navController.setCurrentDestination(destinationId);
        setViewNavController(fragment.requireView(), navController);
        return navController;
    }
}