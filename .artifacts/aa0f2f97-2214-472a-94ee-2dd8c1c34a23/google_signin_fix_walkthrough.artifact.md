# Google Sign-In and Account Chooser Fix — Walkthrough & Report

## 1. Root Cause of Restaurant Google Sign-In Failure
- **Root Cause**: When restaurant owners authenticated with Google, `finishSession()` invoked `vm.resolveSession()`, which incorrectly assumed any new Google user was a customer and automatically called `ensureUserDocument`, creating a Customer profile (`Role.Customer`, `status: "Active"`) instead of checking for restaurant application status and loading the restaurant onboarding form.
- **Fix**: Updated Google sign-in flow to correctly route restaurant owner sign-ins (`showRestaurantAuthDialog = true`) through `fetchRestaurantApplicationStatus` to check for existing applications, pending status, approval, rejection, suspension, or new applicant onboarding (`NEW_APPLICANT`).

## 2. Forcing Google Account Chooser on Every Sign-In Attempt
- Whenever the user initiates Google sign-in ("Continue with Google" or "Restaurant Sign In / Continue with Google"), the app now explicitly calls `GoogleSignIn.getClient(context, options).signOut().addOnCompleteListener { client.signInIntent }`. This clears any cached Google Sign-In session state so the Google account picker ("Choose an account") is presented on every sign-in attempt.

## 3. Logout and Account Switching State Cleanup
- When signing out (from app settings, navigation drawer, or status screens), the app signs out from Firebase Authentication (`auth.signOut()`) **and** signs out from the Google Sign-In client (`GoogleSignIn.getClient(context, options).signOut()`), clearing all cached session state and ensuring the next sign-in opens the account chooser.

## 4. Files Changed
- [AuthScreens.kt](file:///C:/Users/user/Dilla-Food-Delivery-Mobile-App/app/src/main/java/com/dilla/food/ui/AuthScreens.kt): Added Google Sign-In client logout before launching sign-in intent to force account selection; updated sign-out helpers.
- [MainActivity.kt](file:///C:/Users/user/Dilla-Food-Delivery-Mobile-App/app/src/main/java/com/dilla/food/MainActivity.kt): Added Google Sign-In sign-out in global `signOut` handler.
- [walkthrough.artifact.md](file:///C:/Users/user/Dilla-Food-Delivery-Mobile-App/.artifacts/aa0f2f97-2214-472a-94ee-2dd8c1c34a23/walkthrough.artifact.md): Updated walkthrough documentation.

## 5. Build and Test Results
- `.\gradlew :app:compileDebugKotlin` — **SUCCESS**
- `.\gradlew :app:assembleDebug` — **SUCCESS**
- `.\gradlew :app:testDebugUnitTest` — **4 tests passed successfully**
- `.\gradlew :app:lintDebug` — **SUCCESS**
