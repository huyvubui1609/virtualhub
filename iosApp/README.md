# iOS Receipt Viewer

The iOS app displays bundled ESC/POS samples and locally imported `.bin` files. It sends receipt bytes through the shared `VirtualHubCore` Kotlin Multiplatform framework, then shows the parsed status and a rendered receipt image. It includes a sample list, file importer, scrolling receipt view, parse-error display, and VoiceOver accessibility.

The app requires iOS 16 or later. It processes receipt data locally and does not listen on the network.

## Build in CI

The `ios-app` GitHub Actions job builds the `VirtualHubCore` static framework with Gradle, generates the Xcode project with XcodeGen from `project.yml`, and runs unit and UI tests on an iPhone simulator. The app is built and archived without signing.

1. Open the VirtualHub repository Actions page.
2. Select a green workflow run.
3. Download the `ReceiptViewer-unsigned.ipa` or `ReceiptViewer-adhoc.ipa` artifact. An adhoc IPA is signed for ad-hoc distribution and does not require a certificate from CI.

Both IPA variants are also available as artifacts with 14-day retention. The unsigned archive is not a launchable App Store package.

## Run on a real iPhone

### BrowserStack App Live

Upload `ReceiptViewer-adhoc.ipa` if available, or `ReceiptViewer-unsigned.ipa`, through the App Live dashboard.

The upload API also accepts the IPA:

```sh
curl -u "$BROWSERSTACK_USERNAME:$BROWSERSTACK_ACCESS_KEY" \
  -X POST https://api-cloud.browserstack.com/app-live/upload \
  -F file=@ReceiptViewer-adhoc.ipa
```

Then select an iPhone in App Live. The CI IPA from build `03dbdd1` was checked manually this way: it launched on a real iPhone in App Live and rendered a sample receipt.

### Sideloadly

Sideloadly can install the IPA on your own iPhone with a free Apple ID. iOS may require Developer Mode to be enabled on the device. Apps installed with a free Apple ID normally expire after 7 days and must be re-sideloaded.

TestFlight and App Store distribution require the paid Apple Developer Program and are outside this repository's scope.
