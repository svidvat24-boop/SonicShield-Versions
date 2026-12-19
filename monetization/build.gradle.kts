plugins {
  alias(libs.plugins.android.library)
}

android {
  namespace = "com.example.monetization"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    minSdk = 24
  }

  buildTypes {
    debug {
      buildConfigField("boolean", "USE_BILLING_TEST_ENVIRONMENT", "true")
      buildConfigField("String", "ADMOB_APP_ID", "\"ca-app-pub-3940256099942544~3347511713\"")
      buildConfigField("String", "ADMOB_REWARDED_UNIT_ID", "\"ca-app-pub-3940256099942544/5224354917\"")
    }
    release {
      buildConfigField("boolean", "USE_BILLING_TEST_ENVIRONMENT", "false")
      // Replace with production AdMob App ID and Rewarded Ad Unit ID before Play release.
      buildConfigField("String", "ADMOB_APP_ID", "\"ca-app-pub-3940256099942544~3347511713\"")
      buildConfigField("String", "ADMOB_REWARDED_UNIT_ID", "\"ca-app-pub-3940256099942544/5224354917\"")
    }
  }

  buildFeatures {
    buildConfig = true
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.play.billing.ktx)
  implementation(libs.google.ads.mobile.sdk)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
}
