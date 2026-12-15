import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:plezy/navigation/detail_page_budget.dart';

void main() {
  setUp(DetailPageBudget.instance.debugReset);
  tearDown(DetailPageBudget.instance.debugReset);

  final navigatorKey = GlobalKey<NavigatorState>();

  Future<void> pumpApp(WidgetTester tester) async {
    await tester.pumpWidget(MaterialApp(navigatorKey: navigatorKey, home: const Text('start')));
  }

  Future<void> push(WidgetTester tester, String name, {bool detail = true}) async {
    navigatorKey.currentState!.push(
      MaterialPageRoute<void>(builder: (_) => detail ? DetailPageBudgetScope(child: Text(name)) : Text(name)),
    );
    await tester.pumpAndSettle();
  }

  bool kept(String name) => find.text(name, skipOffstage: false).evaluate().isNotEmpty;

  testWidgets('keeps the last five detail pages and drops older ones', (tester) async {
    await pumpApp(tester);
    for (var i = 1; i <= 7; i++) {
      await push(tester, 'detail $i');
    }

    expect(kept('detail 1'), isFalse);
    expect(kept('detail 2'), isFalse);
    for (var i = 3; i <= 7; i++) {
      expect(kept('detail $i'), isTrue, reason: 'detail $i');
    }
    expect(DetailPageBudget.instance.openPages, 5);

    // Back walks the five, then lands where the run began.
    for (var i = 7; i >= 3; i--) {
      expect(find.text('detail $i'), findsOneWidget);
      navigatorKey.currentState!.pop();
      await tester.pumpAndSettle();
    }
    expect(find.text('start'), findsOneWidget);
    expect(DetailPageBudget.instance.openPages, 0);
  });

  testWidgets('five or fewer change nothing', (tester) async {
    await pumpApp(tester);
    for (var i = 1; i <= 5; i++) {
      await push(tester, 'detail $i');
    }
    for (var i = 1; i <= 5; i++) {
      expect(kept('detail $i'), isTrue);
    }
  });

  testWidgets('other pages are neither counted nor taken out', (tester) async {
    await pumpApp(tester);
    await push(tester, 'search', detail: false);
    for (var i = 1; i <= 6; i++) {
      await push(tester, 'detail $i');
    }
    await push(tester, 'player', detail: false);

    expect(kept('search'), isTrue);
    expect(kept('detail 1'), isFalse);
    expect(kept('player'), isTrue);
    expect(find.text('player'), findsOneWidget);
  });

  testWidgets('popped pages leave the count', (tester) async {
    await pumpApp(tester);
    for (var i = 1; i <= 3; i++) {
      await push(tester, 'detail $i');
    }
    navigatorKey.currentState!.pop();
    await tester.pumpAndSettle();
    expect(DetailPageBudget.instance.openPages, 2);
  });
}
