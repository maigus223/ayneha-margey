// SPDX-License-Identifier: GPL-3.0-or-later
// Construit app/src/main/assets/lexique.tsv (section « Apprendre AYNEHA ») à partir du lexique 04 du site ayneha.org.
// Utilisation : node tools/lexique/gen_lexique.js <dossier du site> app/src/main/assets/lexique.tsv
// Une ligne « # » par thème : #identifiant<TAB>français<TAB>anglais
// puis une ligne par mot : AYNEHA (ordre logique)<TAB>latin<TAB>français<TAB>anglais
global.window = global;
const path = require('path'), fs = require('fs');
const site = path.resolve(process.argv[2]);
require(site + '/dico/ayneha.js');
require(site + '/assets/js/lexique-data.js');
const A = window.Ayneha;
// Les mots des applications (« numerique ») ne sont pas du vocabulaire courant : on ne les enseigne pas.
const EXCLUS = ['numerique'];
const propre = t => t.replace(/[\t\n\u00A0]/g, ' ').replace(/ +/g, ' ').trim();
// Nombres : 0 à 100, puis seulement les centaines, milliers et nombres ronds.
function garder(e) {
  if (e.cat !== 'nombres') return true;
  const m = e.fr.match(/\(([\d\s]+)\)/) || e.fr.match(/^([\d\s\u202F\u00A0]+)$/);
  if (!m) return false;
  const n = m[1].replace(/\D/g, '');
  return Number(n) <= 100 || /^[1-9]0+$/.test(n);
}
// « hin (hi-n) » : la parenthèse donne les syllabes ; on écrit le mot d'après elle (n muette, pas de voyelle nasale).
function ecrire(latin) {
  let affiche = latin, codes = latin;
  const re = /(\S+) \(([^()\s]*-[^()\s]*)\)/;
  let m;
  while ((m = codes.match(re))) {
    const syll = m[2].split('-').map(s => A.transcribe(s).text).join('');
    codes = codes.replace(re, () => syll);
    affiche = affiche.replace(re, () => m[1]);
  }
  return [affiche, A.transcribe(codes).text];
}
const sortie = [];
let n = 0;
for (const c of window.AYNEHA_LEXIQUE_CAT) {
  if (EXCLUS.includes(c.id)) continue;
  const mots = window.AYNEHA_LEXIQUE.filter(e => e.cat === c.id && garder(e));
  if (!mots.length) continue;
  sortie.push('#' + [c.id, c.fr, c.en].join('\t'));
  for (const e of mots) {
    const [latin, ay] = ecrire(propre(e.latin));
    sortie.push([ay, latin, propre(e.fr), propre(e.en)].join('\t')); n++;
  }
}
fs.writeFileSync(process.argv[3], sortie.join('\n') + '\n');
console.log(n + ' mots');
