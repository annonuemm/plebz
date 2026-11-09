import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:plezy/i18n/strings.g.dart';
import 'package:plezy/redesign/ocker_skin.dart';
import 'package:plezy/theme/mono_theme.dart';
import 'package:plezy/theme/mono_tokens.dart';
import 'package:plezy/services/plebz_prefs.dart';
import 'package:plezy/widgets/video_controls/widgets/screen_lock_overlay.dart';

/// Plezy 2.26's unlock prompt in Plebz's looks: a glass capsule over the
/// picture, then the accent once armed — in Glas and in Flach alike.
void main() {
  setUp(() => LocaleSettings.setLocaleSync(AppLocale.en));

  for (final variant in [AppThemeVariant.glasV2, AppThemeVariant.flach]) {
    testWidgets('under ${variant.name} the prompt is the look\'s capsule, then the accent', (tester) async {
      var unlocked = 0;
      await tester.pumpWidget(
        MaterialApp(
          theme: monoTheme(MonoPalette.dark, variant: variant),
          home: Scaffold(body: ScreenLockOverlay(onUnlock: () => unlocked++)),
        ),
      );
      await tester.pump();

      final prompt = find.text(t.videoControls.tapToUnlock);
      expect(prompt, findsOneWidget);
      expect(find.ancestor(of: prompt, matching: find.byType(OckerGlass)), findsOneWidget);

      await tester.tap(prompt);
      await tester.pump();
      final armed = find.text(t.videoControls.tapAgainToUnlock);
      expect(armed, findsOneWidget);
      expect(find.ancestor(of: armed, matching: find.byType(OckerGlass)), findsNothing);
      final context = tester.element(armed);
      final fill = tester
          .widgetList<Container>(find.ancestor(of: armed, matching: find.byType(Container)))
          .map((box) => box.decoration)
          .whereType<BoxDecoration>()
          .firstWhere((decoration) => decoration.color != null);
      expect(fill.color, tokens(context).accent);

      await tester.tap(armed);
      await tester.pump();
      expect(unlocked, 1);
      await tester.pump(ScreenLockOverlay.promptDuration);
    });
  }
}
