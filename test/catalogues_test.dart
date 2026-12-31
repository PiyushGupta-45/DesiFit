import 'package:desi_fit/data/exercises.dart';
import 'package:desi_fit/data/foods.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('food names are unique even after merging a legacy catalogue', () {
    final names = indianFoods.map((f) => f.name.trim().toLowerCase()).toSet();
    expect(names.length, indianFoods.length);
    final old = [legacyRecipeFood('paneer (raw)')!, legacyRecipeFood('onion bhaji')!];
    expect(searchFoods('', extra: [...old, ...indianFoods]), hasLength(names.length));
    expect(searchFoods('tofu').where((f) => f.name == 'Tofu'), hasLength(1));
    expect(searchFoods('onion bhaji', extra: old).single.name, 'Onion Pakora');
    expect(searchFoods('raw paneer', extra: old).single.unit, '100 g');
    expect(old.first.unit, '50 g');
  });

  test('boiled pulses use cooked grams and sabzi aliases avoid duplicates', () {
    final rajma = searchFoods('boiled rajma').single;
    expect(rajma.weightBased, isTrue);
    expect(rajma.calc(1.5, rajma.defaultStyle).kcal, closeTo(190.5, 0.01));
    expect(rajma.styles, [CookStyle.plain]);
    expect(searchFoods('boiled chana'), hasLength(3));
    expect(searchFoods('boiled chole').single.name, contains('Kabuli'));
    expect(searchFoods('boiled moong').single.oil, 0);
    expect(searchFoods('gajar matar').first.unit, '1 katori (150 g)');
    final methi = searchFoods('Methi Aloo').single;
    expect(searchFoods('Aloo Methi', extra: [methi]).single, same(methi));
    expect(searchFoods('आलू मेथी').single, same(methi));
  });

  test('drinks are searchable offline and survive catalogue refresh', () {
    final drinks = searchFoods('beverages');
    expect(drinks.length, greaterThan(69));
    for (final word in ['cold drinks', 'coldrinks', 'shakes', 'smoothies', 'juices']) {
      final results = searchFoods(word);
      expect(results, isNotEmpty, reason: word);
      for (final food in results.where(isDrink)) {
        expect(food.unit, contains('ml'));
        expect(food.oil, 0);
        expect(food.weightBased, isFalse);
      }
    }
    expect(searchFoods('banana milk shake').single.unit, '1 glass (250 ml)');
    expect(searchFoods('कोला'), isNotEmpty);
    expect(searchFoods('beverages', extra: drinks), hasLength(drinks.length));
  });

  test('each exercise has one name and a valid category', () {
    final seen = <String>{};
    for (final e in exercises) {
      final key = e.name.toLowerCase().replaceAll(RegExp('[^a-z0-9]'), '');
      expect(seen.add(key), isTrue, reason: e.name);
      expect(e.name, isNot(contains('/')));
      expect(exerciseCategories, contains(e.category));
      expect(e.met, greaterThan(0));
    }
    expect(exercises.map((e) => e.category).toSet(), exerciseCategories.toSet());
    Exercise find(String name) => exercises.singleWhere((e) => e.name == name);
    expect(find('Lying Leg Curl').category, 'Hamstrings');
    expect(find('Hanging Leg Raises').category, 'Core & Abs');
    expect(find('Close-Grip Bench Press').category, 'Triceps');
    expect(find('Chin-Ups').category, 'Back');
    expect(find('Pull-Ups').category, 'Back');
    expect(matchesExercise(find('Push-Ups'), 'pushups'), isTrue);
    expect(matchesExercise(find('Skipping Rope'), 'jump rope'), isTrue);
    expect(exercises.where((e) => matchesExercise(e, 'farmers walk')), hasLength(1));
  });
}
