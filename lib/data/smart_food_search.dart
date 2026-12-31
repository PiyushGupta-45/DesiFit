import 'foods.dart';

// Keys are catalogue names. Aliases never carry separate nutrition data.
const _aliases = {
  'Potato (raw)': 'aloo|alu|aaloo|potatoes|आलू',
  'Cauliflower (raw)': 'gobi|gobhi|phool gobhi|phool gobi|गोभी|फूल गोभी|गोबी',
  'Green Peas': 'peas|matar|mattar|mutter|hara matar|मटर',
  'Carrot (raw)': 'gajar|gaajar|carrots|गाजर',
  'Onion (raw)': 'onions|pyaz|pyaaz|pyaj|pyaaj|प्याज|प्याज़',
  'Tomato (raw)': 'tomatoes|tamatar|tamater|टमाटर',
  'Eggplant (raw)': 'baingan|brinjal|बैंगन',
  'Spinach (raw)': 'palak|paalak|पालक',
  'Cabbage (raw)': 'patta gobhi|patta gobi|band gobi|पत्ता गोभी',
  'Green Capsicum': 'shimla mirch|capsicum|bell pepper|शिमला मिर्च',
  'Cucumber (raw)': 'kheera|khira|खीरा',
  'Beetroot (raw)': 'chukandar|chukundar|चुकंदर',
  'French Beans': 'beans|फ्रेंच बीन्स',
  'Garlic': 'lahsun|lehsun|लहसुन',
  'Ginger': 'adrak|अदरक',
  'Green Chilli': 'hari mirch|हरी मिर्च',
  'Coriander Leaves': 'dhaniya|cilantro|धनिया',
  'Paneer (ingredient)': 'paneer|panir|cottage cheese|पनीर',
  'Tofu': 'tofu|tofoo|टोफू',
  'Curd / Dahi': 'curd|dahi|yogurt|yoghurt|दही',
  'Milk (full fat)': 'milk|doodh|dudh|दूध',
  'Roti / Chapati': 'roti|rotis|chapati|chapatti|रोटी|चपाती',
  'Steamed Rice': 'rice|chawal|chaawal|चावल',
  'Whole Wheat Flour': 'atta|aata|आटा',
  'Rolled Oats (dry)': 'oats|ओट्स',
  'Besan (dry)': 'besan|gram flour|बेसन',
  'Boiled Egg': 'egg|eggs|anda|ande|अंडा|अंडे',
  'Boiled Kabuli Chana (Chole)': 'kabuli chana|chickpeas|boiled chole',
  'Boiled Kala Chana': 'kala chana|black chickpeas',
  'Banana': 'kela|kele|bananas|केला',
  'Apple': 'seb|apples|सेब',
  'Masala Chai': 'chai|tea|चाय',
  'Salt': 'namak|नमक',
  'Turmeric Powder': 'haldi|हल्दी',
  'Ghee': 'ghi|घी',
};

const _ignore = {
  'ki', 'ka', 'ke', 'aur', 'and', 'with', 'sabji', 'sabzi', 'sabzee',
  'plus', 'of', 'की', 'का', 'के', 'और', 'सब्जी', 'सब्ज़ी', 'साथ',
};
const _units = {
  'g': 'g', 'gm': 'g', 'gms': 'g', 'gram': 'g', 'grams': 'g', 'ग्राम': 'g',
  'kg': 'kg', 'kilo': 'kg', 'किलो': 'kg',
  'ml': 'ml', 'मिली': 'ml', 'l': 'l', 'liter': 'l', 'litre': 'l', 'लीटर': 'l',
  'piece': 'pc', 'pieces': 'pc', 'pcs': 'pc', 'pc': 'pc', 'पीस': 'pc',
  'bowl': 'katori', 'katori': 'katori', 'कटोरी': 'katori',
  'glass': 'glass', 'गिलास': 'glass', 'cup': 'cup', 'कप': 'cup',
  'tsp': 'tsp', 'tbsp': 'tbsp', 'serving': 'serving', 'servings': 'serving',
};

final _token = RegExp(r'\d+(?:\.\d+)?|[a-z\u0900-\u0963\u0970-\u097f]+');

List<String> _words(String value) => _token
    .allMatches(value.toLowerCase().replaceAllMapped(RegExp('[०-९]'),
        (m) => (m[0]!.codeUnitAt(0) - 0x966).toString()))
    .map((m) => m[0]!)
    .where((word) => !_ignore.contains(word))
    .toList();

// Bounded edit distance, including swapped neighbouring letters.
int _distance(String a, String b, int limit) {
  if ((a.length - b.length).abs() > limit) return limit + 1;
  var previous = List.generate(b.length + 1, (i) => i);
  var older = previous;
  for (var i = 1; i <= a.length; i++) {
    final row = <int>[i];
    var best = i;
    for (var j = 1; j <= b.length; j++) {
      var cost = previous[j - 1] + (a[i - 1] == b[j - 1] ? 0 : 1);
      if (previous[j] < cost) cost = previous[j] + 1;
      if (row.last < cost) cost = row.last + 1;
      if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1] &&
          older[j - 2] < cost) {
        cost = older[j - 2] + 1;
      }
      row.add(cost);
      if (cost < best) best = cost;
    }
    if (best > limit) return limit + 1;
    older = previous;
    previous = row;
  }
  return previous.last;
}

class FoodPortion {
  final FoodItem food;
  final String unit;
  final double _factor;
  double amount;
  FoodPortion._(this.food, this.amount, this.unit, this._factor);

  double get servings => amount * _factor;
  bool get valid => amount > 0 && servings.isFinite;
  double? get estimatedGrams =>
      unit == 'pc' && food.weightBased ? servings * 100 : null;

  Map<String, dynamic> get recipeEntry => {
    'name': food.name,
    'byWeight': food.weightBased,
    'amount': food.weightBased ? servings * 100 : servings,
  };

  static FoodPortion? make(FoodItem f, double? qty, String? unit) {
    final description = f.unit.toLowerCase();
    final size = RegExp(r'(\d+(?:\.\d+)?)\s*(ml|g)\b').firstMatch(description);
    if (unit == 'kg' || unit == 'l') {
      qty = (qty ?? 1) * 1000;
      unit = unit == 'kg' ? 'g' : 'ml';
    }
    if (unit == 'g' || unit == 'ml') {
      if (size == null || size[2] != unit) return null;
      return FoodPortion._(f, qty ?? 1, unit!, 1 / double.parse(size[1]!));
    }
    if (f.weightBased && (unit == 'pc' || (unit == null && qty != null))) {
      // Match the recipe builder's 30 g default for raw pieces.
      return FoodPortion._(f, qty ?? 1, 'pc', f.cat == 'Ingredients' ? 0.3 : 1);
    }
    if (f.weightBased && unit == null) return FoodPortion._(f, 100, 'g', .01);
    if (unit != null && unit != 'serving' && unit != 'pc' &&
        !description.contains(unit)) {
      return null;
    }
    final pieces = RegExp(r'^(\d+) pieces').firstMatch(description);
    final factor = unit == 'pc' && pieces != null ? 1 / int.parse(pieces[1]!) : 1.0;
    return FoodPortion._(f, qty ?? 1, unit ?? 'serving', factor);
  }
}

List<FoodPortion> smartFoodSearch(String query, List<FoodItem> foods) {
  final words = _words(query);
  if (words.isEmpty || words.length > 60) return [];
  final index = <String, FoodItem>{};
  for (final food in foods) {
    final name = food.name.replaceAll(RegExp(r' \((raw|ingredient|dry)\)$'), '');
    for (final term in [name, food.name, food.hindi, ...?_aliases[food.name]?.split('|')]) {
      final key = _words(term).join(' ');
      if (key.isNotEmpty) index.putIfAbsent(key, () => food);
    }
  }
  FoodItem? fuzzy(String word) {
    if (word.length < 4 || word.length > 32 || double.tryParse(word) != null) return null;
    // Collapse accidental key repeats before applying the typo limit.
    word = word.replaceAllMapped(RegExp(r'([a-z])\1{2,}'), (m) => m[1]!);
    if (index.containsKey(word)) return index[word];
    var best = word.length >= 7 ? 2 : 1;
    FoodItem? match;
    for (final entry in index.entries) {
      if (entry.key.contains(' ')) continue;
      final distance = _distance(word, entry.key, best);
      if (distance < best || (distance == best && match == null)) {
        best = distance;
        match = entry.value;
      }
    }
    return match;
  }

  final result = <FoodPortion>[];
  var i = 0;
  double? number() => i < words.length ? double.tryParse(words[i]) : null;
  String? readUnit() {
    final unit = i < words.length ? _units[words[i]] : null;
    if (unit != null) i++;
    return unit;
  }

  while (i < words.length) {
    var qty = number();
    String? unit;
    if (qty != null) {
      i++;
      unit = readUnit();
    }
    if (i == words.length) return [];
    final word = words[i];
    FoodItem? food;
    var end = i + 1;
    // Prefer separate raw ingredients while the original dish stays in search.
    final rawPair = index[word]?.cat == 'Ingredients' && i + 1 < words.length &&
        index[words[i + 1]]?.cat == 'Ingredients';
    if (!rawPair) {
      for (var n = 5; n >= 2; n--) {
        if (i + n > words.length) continue;
        food = index[words.sublist(i, i + n).join(' ')];
        if (food != null) {
          end = i + n;
          break;
        }
      }
    }
    food ??= index[word] ?? fuzzy(word);
    if (food == null) return [];
    i = end;
    if (qty == null && number() != null &&
        (i + 1 == words.length || _units.containsKey(words[i + 1]) ||
            (i + 2 < words.length && double.tryParse(words[i + 2]) != null))) {
      qty = number();
      i++;
      unit = readUnit();
    }
    final portion = FoodPortion.make(food, qty, unit);
    if (portion == null || !portion.valid) return [];
    result.add(portion);
  }
  return result;
}
