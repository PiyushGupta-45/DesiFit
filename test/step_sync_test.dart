import 'dart:ui' show AppLifecycleState;

import 'package:desi_fit/state.dart';
import 'package:desi_fit/widgets/step_summary.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:provider/provider.dart';

void main() {
  testWidgets('late login does not stop a mounted Home counter', (tester) async {
    const channel = MethodChannel('desifit/steps');
    final messenger = tester.binding.defaultBinaryMessenger;
    final day = DateTime.now();
    final key = day.toIso8601String().split('T').first;
    var count = 0;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'session') return null;
      return {'enabled': true, 'supported': true, key: count};
    });
    final state = AppState();
    addTearDown(() {
      state.dispose();
      messenger.setMockMethodCallHandler(channel, null);
    });
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    state.syncStepsOnHomeMount();
    await tester.pump();
    await state.setStepSession('test.eyJzdWIiOiIxIn0.test', 'https://example.invalid');
    count = 27;
    await tester.pump(const Duration(seconds: 5));
    expect(state.stepsOn(day), 27);
  });

  testWidgets('sensor retry keeps saved steps and does not request enable again',
      (tester) async {
    const channel = MethodChannel('desifit/steps');
    final messenger = tester.binding.defaultBinaryMessenger;
    final key = DateTime.now().toIso8601String().split('T').first;
    var connected = false;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method != 'read') throw MissingPluginException();
      return {
        'enabled': connected,
        'requested': true,
        'supported': true,
        key: 123,
      };
    });
    final state = AppState();
    addTearDown(() {
      state.dispose();
      messenger.setMockMethodCallHandler(channel, null);
    });
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    state.syncStepsOnHomeMount();
    await tester.pumpWidget(ChangeNotifierProvider.value(
      value: state,
      child: const MaterialApp(home: Scaffold(body: StepSummary(hero: true))),
    ));
    await tester.pump();
    expect(find.text('Enable step tracking'), findsNothing);
    await tester.tap(find.textContaining('Reconnecting'));
    await tester.pumpAndSettle();
    expect(find.text('Background steps'), findsNothing);
    connected = true;
    await tester.pump(const Duration(seconds: 5));
    await tester.pump();
    expect(find.textContaining('Reconnecting'), findsNothing);
    await tester.tap(find.textContaining('123 steps'));
    await tester.pumpAndSettle();
    expect(find.text('Background steps'), findsNothing);
    expect(state.stepsOn(DateTime.now()), 123);
  });

  testWidgets('steps refresh immediately, then every five seconds while visible',
      (tester) async {
    const channel = MethodChannel('desifit/steps');
    final messenger = tester.binding.defaultBinaryMessenger;
    final today = DateTime.now();
    final key = today.toIso8601String().split('T').first;
    var reads = 0;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method != 'read') throw MissingPluginException();
      return {'enabled': true, 'supported': true, key: ++reads * 100};
    });
    final state = AppState();
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    state.syncStepsOnHomeMount();
    await tester.pump();
    expect(state.stepsOn(today), 100);
    await tester.pump(const Duration(seconds: 4));
    expect(reads, 1);
    await tester.pump(const Duration(seconds: 1));
    expect(state.stepsOn(today), 200);
    expect(state.stepCalories(today), 8);
    state.syncStepsOnHomeMount();
    await tester.pump();
    expect(reads, 3);
    await tester.pump(const Duration(seconds: 5));
    expect(reads, 4);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.hidden);
    await tester.pump(const Duration(seconds: 10));
    expect(reads, 4);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pump();
    expect(reads, 5);
    state.dispose();
    messenger.setMockMethodCallHandler(channel, null);
  });
}
