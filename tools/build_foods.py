"""USDA FoodData Central SR Legacy (CC0) -> Dropi's compact food file.
One food per line: name<TAB>carbs<TAB>sugars<TAB>fibre<TAB>protein<TAB>fat<TAB>portions
Numbers per 100 g. Carbs are NET (USDA's carbohydrate by difference minus fibre), as on
European labels and everywhere else in Dropi. Portions: "1 cup, chopped=150|1 medium=173".
"""
import csv, sys, os
src, out = sys.argv[1], sys.argv[2]
def rows(n): return csv.DictReader(open(os.path.join(src, n), encoding='utf-8'))
skip_cat = {'3', '24', '27'}  # baby foods, American Indian/Alaska Native, quality control
foods = {r['fdc_id']: r['description'].strip() for r in rows('food.csv') if r['food_category_id'] not in skip_cat}
want = {'1005': 'carb', '2000': 'sugar', '1079': 'fibre', '1003': 'protein', '1004': 'fat'}
nut = {}
for r in rows('food_nutrient.csv'):
    k = want.get(r['nutrient_id'])
    if k and r['fdc_id'] in foods and r['amount'] != '':
        nut.setdefault(r['fdc_id'], {})[k] = float(r['amount'])
units = {r['id']: r['name'] for r in rows('measure_unit.csv')}
frac = {0.25: '¼', 0.5: '½', 0.75: '¾', 0.333: '⅓', 0.33: '⅓', 0.667: '⅔', 0.67: '⅔'}
def amt(a):
    a = float(a)
    if a in frac: return frac[a]
    return str(int(a)) if a == int(a) else ('%.2f' % a).rstrip('0').rstrip('.')
por = {}
for r in rows('food_portion.csv'):
    if r['fdc_id'] not in foods or not r['gram_weight']: continue
    u = units.get(r['measure_unit_id'], '')
    if u in ('oz', 'lb', 'paired cooked w', 'paired raw w', 'dripping w'): continue
    mod = r['modifier'].strip().replace('|', ' ').replace('=', ' ')
    desc = (amt(r['amount'] or 1) + ' ' + ('' if u == 'undetermined' else u + (', ' if mod else '')) + mod).strip()
    g = float(r['gram_weight'])
    desc = desc.replace('NLEA serving', 'serving')
    if ' oz' in ' ' + desc or ' lb' in ' ' + desc or ' fl oz' in desc: continue
    if not desc or g <= 0 or g > 2000 or len(desc) > 40: continue
    por.setdefault(r['fdc_id'], []).append((int(r['seq_num'] or 0), desc, round(g)))
def f(v): return '' if v is None else ('%.1f' % v).rstrip('0').rstrip('.')
n = 0
with open(out, 'w', encoding='utf-8') as o:
    o.write('# USDA FoodData Central, SR Legacy (April 2018), public domain (CC0). Per 100 g; carbs are net (fibre taken off).\n')
    for fid, name in sorted(foods.items(), key=lambda x: x[1].lower()):
        v = nut.get(fid, {})
        if 'carb' not in v: continue
        fib = v.get('fibre')
        net = max(0.0, v['carb'] - (fib or 0.0))
        ps = sorted(por.get(fid, []))[:4]
        o.write('\t'.join([name.replace('\t', ' '), f(net), f(v.get('sugar')), f(fib), f(v.get('protein')), f(v.get('fat')),
                           '|'.join(f'{d}={g}' for _, d, g in ps)]) + '\n')
        n += 1
print(n, 'foods')
