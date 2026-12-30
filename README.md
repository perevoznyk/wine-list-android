# 🍷 Wine List

A simple, private, and offline-first Android app for keeping track of the wines you love. Snap a photo of a bottle, give it a rating, remember where you bought it, and keep your whole collection neatly organized—right on your phone.

No accounts. No subscriptions. No internet connection required.

---

## ✨ Features

### Keep Track of Your Wines
- **Quick wine entries**: Save each wine's **name**, **star rating (0–5 stars)**, **type**, **country**, and **shop**.
- **Handy suggestions**: Pick common wine types with a single tap (*Red Wine, White Wine, Rosé, Sparkling, Dessert, Fortified*) or type your own. Built-in autocomplete suggestions make entering countries and shops effortless.
- **Long-press to delete**: Quickly remove an entry directly from the list with a confirmation prompt.

### Photos & Google Search
- **Camera or Gallery**: Take a photo of the bottle label right in the app or choose one from your gallery. Photos are automatically rotated and resized to save storage space.
- **Share from other apps**: Found a wine photo in your gallery or messaging app? Share it directly to **Wine List** to start a new entry with that photo attached.
- **Identify a bottle**: Tap a wine's photo in the editor to search it with Google Lens (or open the share sheet).

### Find Any Bottle in Seconds
- **Instant search**: Search across wine name, type, country, and shop.
- **Sort your way**: Order by **Name A–Z**, **Rating (best first)**, or **Newest first**. Your preferred sort order is remembered automatically.
- **Filter by type**: Narrow your list down to just reds, whites, sparkling, or any custom type you've added.

### Export, Print & Backup
- **Print & Save as PDF**: Print your current list or save it as a clean A4 PDF complete with circular bottle photos, star ratings, and details. (Exports respect your active search, sort, and filter!)
- **CSV Import & Export**: Export your collection to a spreadsheet-friendly CSV (UTF-8 with BOM so accented names open properly in Excel). Importing supports both `,` and `;` delimiters and automatically skips duplicates.
- **Export Photos (ZIP)**: Save all your bottle photos into a single ZIP file, each named after its wine.
- **Full Backup & Restore**: Create a complete ZIP backup containing all wine details and photos, and restore it anytime—great when switching phones.

---

## 🔒 Privacy

All your data and photos are stored locally on your device in an SQLite database and private app storage. **Wine List** does not require an account, does not collect analytics, and does not upload your data anywhere.

---

## 📋 Requirements

- **Android 8.0 (Oreo, API 26)** or newer

---

## 🛠️ Building from Source

### Prerequisites
- [Android Studio](https://developer.android.com/studio) (latest stable recommended)
- JDK 17
- Android SDK 35

### Steps
1. Clone this repository:
   ```bash
   git clone https://github.com/<your-username>/WineList.git
   ```
2. Open the project folder in **Android Studio** and let Gradle sync.
3. Run the app on an emulator or physical Android device using the **Run** button, or build a debug APK from the terminal:
   - **macOS / Linux:**
     ```bash
     ./gradlew assembleDebug
     ```
   - **Windows:**
     ```powershell
     gradlew.bat assembleDebug
     ```
   The generated APK will be located at `app/build/outputs/apk/debug/app-debug.apk`.

---

## 🧰 Built With

- **Kotlin** (2.0.20)
- **Jetpack Compose** & **Material 3**
- **SQLite** (local persistence via `SQLiteOpenHelper`)
- **AndroidX ExifInterface** (automatic photo orientation)
- **Kotlin Coroutines** (smooth background image & file operations)
- **Android PdfDocument & PrintManager** (PDF export and printing)
