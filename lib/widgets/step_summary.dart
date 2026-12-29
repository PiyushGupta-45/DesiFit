import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../state.dart';
import 'glass.dart';

class StepSummary extends StatelessWidget {
  const StepSummary({super.key, this.day, this.hero = false});
  final DateTime? day;
  final bool hero;

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final date = day ?? DateTime.now();
    final steps = state.stepsOn(date);
    if (state.stepSupported == null ||
        (!hero &&
            steps == 0 &&
            (!state.stepEnabled || !sameDay(date, DateTime.now())))) {
      return const SizedBox.shrink();
    }
    final enable = hero && state.stepSupported! && !state.stepRequested;
    final color = hero ? Colors.white : C.mint;
    final label = enable
        ? 'Enable step tracking'
        : hero && state.stepRequested && !state.stepEnabled
            ? '$steps steps · Reconnecting'
        : !state.stepSupported! && steps == 0
            ? 'Step sensor unavailable'
            : '$steps steps  ~ ${state.stepCalories(date).round()} kcal';
    final row = Row(children: [
      Icon(Icons.directions_walk_rounded, color: color, size: hero ? 18 : 24),
      const SizedBox(width: 5),
      Flexible(
          child: FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(label,
                  style: t(hero ? 14 : 16, w: FontWeight.w800, color: color)))),
    ]);
    if (!hero) {
      return Padding(
          padding: const EdgeInsets.only(bottom: 10),
          child: GlassCard(child: row));
    }
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: enable ? state.enableSteps : null,
      child:
          Padding(padding: const EdgeInsets.symmetric(vertical: 6), child: row),
    );
  }
}
