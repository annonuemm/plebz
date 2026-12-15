import 'package:flutter/widgets.dart';

/// Plebz: keeps at most [maxPages] detail pages on the navigator.
///
/// Detail pages open one from another — the end card's suggestion, a related
/// title, a cast member, the next title from there — and every page below the
/// top keeps its state and its decoded artwork alive so Back can return to
/// it. On a TV box the app runs for days, and such a run never ended, so
/// memory grew and page changes slowed the longer it ran. When a sixth page
/// opens, the oldest is taken out from under the others: Back walks the last
/// five, then lands on the page the run began from.
class DetailPageBudget {
  DetailPageBudget._();

  static final DetailPageBudget instance = DetailPageBudget._();

  static const int maxPages = 5;

  /// Open detail pages, oldest first.
  final List<Route<dynamic>> _pages = [];

  @visibleForTesting
  int get openPages => _pages.length;

  @visibleForTesting
  void debugReset() => _pages.clear();

  void enter(Route<dynamic> route) {
    // Only whole pages count; a detail view inside a dialog or the root route
    // is not one the budget may take away.
    if (route is! PageRoute || route.isFirst || route.settings is Page) return;
    if (_pages.contains(route)) return;
    _pages
      ..removeWhere((page) => !page.isActive)
      ..add(route);
    while (_pages.length > maxPages) {
      _remove(_pages.removeAt(0));
    }
  }

  void leave(Route<dynamic> route) => _pages.remove(route);

  void _remove(Route<dynamic> route) {
    // The navigator is mid-push while the new page builds; take the old one
    // out once that frame is done.
    WidgetsBinding.instance.addPostFrameCallback((_) {
      final navigator = route.navigator;
      if (navigator == null || !navigator.mounted) return;
      if (!route.isActive || route.isCurrent || route.isFirst) return;
      navigator.removeRoute(route);
    });
  }
}

/// Counts the page it sits in against [DetailPageBudget]. Placed at the root
/// of each detail screen's build; it reads its route here rather than in the
/// screen itself so the route's changes (covered, uncovered) rebuild only
/// this widget, not the page.
class DetailPageBudgetScope extends StatefulWidget {
  const DetailPageBudgetScope({super.key, required this.child});

  final Widget child;

  @override
  State<DetailPageBudgetScope> createState() => _DetailPageBudgetScopeState();
}

class _DetailPageBudgetScopeState extends State<DetailPageBudgetScope> {
  Route<dynamic>? _route;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final route = ModalRoute.of(context);
    if (identical(route, _route)) return;
    if (_route case final previous?) DetailPageBudget.instance.leave(previous);
    _route = route;
    if (route != null) DetailPageBudget.instance.enter(route);
  }

  @override
  void dispose() {
    if (_route case final route?) DetailPageBudget.instance.leave(route);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
