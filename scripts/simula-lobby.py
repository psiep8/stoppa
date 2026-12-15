#!/usr/bin/env python3
"""Simulazione automatica di una partita intera per lobby da 4, 5, 6, 7 e 8 posti.

Per ogni misura di lobby il copione crea la stanza, sceglie i posti, avvia e
gioca tutto il giro: punta, vede, passa, dichiara, contesta o accetta, manda
avanti le mani e, in cinque, gioca anche lo Stoppone. Uno solo dei posti e'
umano (chi crea la stanza); gli altri sono bot e giocano da soli nel backend.

Ogni mano il copitone controlla carte, punti, puntino e conti; alla fine
controlla riepilogo, classifica e conservazione delle fiches.

Uso: python3 scripts/simula-lobby.py [--base http://localhost:8080]
"""

from __future__ import annotations

import argparse
import json
import random
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

# Carte a testa e mani per ogni numero di giocatori (vedi RULES.md).
CARTE_A_TESTA = {4: 10, 5: 8, 6: 6, 7: 5, 8: 5}
MANI_TOTALI = {4: 4, 5: 3, 6: 2, 7: 2, 8: 2}

PUNTI = {
    "asso": 16,
    "due": 12,
    "tre": 13,
    "quattro": 14,
    "cinque": 15,
    "sei": 18,
    "sette": 21,
    "fante": 10,
    "cavallo": 10,
    "re": 10,
}
SEMI = ["denari", "coppe", "spade", "bastoni"]


def punti_mano(carte):
    migliore = 0
    for seme in SEMI:
        valori = sorted(
            (PUNTI[c["valore"].lower()] for c in carte if c["seme"].lower() == seme),
            reverse=True,
        )
        migliore = max(migliore, sum(valori[:3]))
    return migliore


def misure_mani(quanti):
    """Carte a testa in ogni mano: 10 carte fanno 3+3+3+1, 5 fanno 3+2."""
    restanti = CARTE_A_TESTA[quanti]
    misure = []
    while restanti > 0:
        quante = min(3, restanti)
        misure.append(quante)
        restanti -= quante
    return misure


class Api:
    def __init__(self, base):
        self.base = base.rstrip("/")

    def chiama(self, metodo, percorso, corpo=None, sessione=None):
        dati = None if corpo is None else json.dumps(corpo).encode()
        richiesta = urllib.request.Request(self.base + percorso, data=dati, method=metodo)
        if corpo is not None:
            richiesta.add_header("Content-Type", "application/json")
        if sessione:
            richiesta.add_header("X-Sessione", sessione)
        try:
            with urllib.request.urlopen(richiesta, timeout=20) as risposta:
                testo = risposta.read().decode()
                try:
                    return risposta.status, (json.loads(testo) if testo else None)
                except json.JSONDecodeError:
                    return risposta.status, testo
        except urllib.error.HTTPError as errore:
            testo = errore.read().decode()
            try:
                corpo_errore = json.loads(testo) if testo else None
            except json.JSONDecodeError:
                corpo_errore = testo
            return errore.code, corpo_errore


def controlla(esiti, nome, condizione, dettaglio=""):
    esiti.append({"nome": nome, "ok": bool(condizione), "dettaglio": dettaglio})
    if not condizione:
        print(f"KO {nome}" + (f" — {dettaglio}" if dettaglio else ""))


def scegli_mossa(rng, stato):
    mano = stato["mano"]
    massima = mano["puntataMassima"]
    if massima == 0:
        if rng.random() < 0.10:
            return ("passa", None)
        return ("punta", 1 + rng.randrange(3))
    scelta = rng.random()
    if scelta < 0.15:
        return ("passa", None)
    if massima < stato["puntataMassima"] and scelta < 0.45:
        return ("punta", massima + 1)
    return ("vedo", None)


def invia_mossa(api, codice, sessione, mossa, gettoni=None):
    if mossa == "punta":
        return api.chiama("POST", f"/api/tavolo/{codice}/punta", {"gettoni": gettoni}, sessione)
    return api.chiama("POST", f"/api/tavolo/{codice}/{mossa}", {}, sessione)


def gioca_lobby(api, esiti, quanti, rng, partite):
    nome = f"Sim{quanti}"
    stato, ingresso = api.chiama("POST", "/api/lobby", {"nome": nome})
    if stato != 200:
        controlla(esiti, f"lobby da {quanti} creata", False, f"{stato} {ingresso}")
        return None, None
    codice = ingresso["stanza"]["codice"]
    sessione = ingresso["sessione"]
    print(f"\n== lobby da {quanti} · stanza {codice} ==")

    stato, stanza = api.chiama("POST", f"/api/lobby/{codice}/posti", {"posti": quanti}, sessione)
    if stato != 200:
        controlla(esiti, f"lobby da {quanti}: posti scelti", False, f"{stato} {stanza}")
        return codice, None
    nomi = [posto["nome"] for posto in stanza["posti"]]
    controlla(esiti, f"lobby da {quanti}: posti giusti", len(nomi) == quanti,
              f"{len(nomi)} posti: {nomi}")
    controlla(esiti, f"lobby da {quanti}: bot dopo di te", nomi[0] == nome and all(
        n.startswith("Bot") for n in nomi[1:]), str(nomi))

    if quanti == 5:
        stato, stanza = api.chiama("POST", f"/api/lobby/{codice}/stoppone",
                                   {"stoppone": True}, sessione)
        controlla(esiti, "lobby da 5: stoppone acceso",
                  stato == 200 and stanza["stoppone"] is True, f"{stato} {stanza}")

    stato, avvio = api.chiama("POST", f"/api/lobby/{codice}/avvia", {}, sessione)
    if stato != 200:
        controlla(esiti, f"lobby da {quanti}: partita avviata", False, f"{stato} {avvio}")
        return codice, None

    misure = misure_mani(quanti)
    mani_viste = set()
    ultimo_mano = None
    ultima_chiusa = None
    mano_corrente = avvio
    for passo in range(4000):
        stato = mano_corrente if mano_corrente is not None else api.chiama(
            "GET", f"/api/tavolo/{codice}", sessione=sessione)[1]
        mano_corrente = None
        if stato is None:
            controlla(esiti, f"lobby da {quanti}: stato leggibile", False, "risposta vuota")
            break
        mano = stato["mano"]
        giocatori = stato["giocatori"]
        mio = giocatori[stato["tuoIndice"]]

        # ---- carte e conti a ogni stato nuovo ----
        firma = (mano["numero"], mano["chiusa"], mano["inDichiarazione"],
                 mano["dichiarazione"], mano["puntataMassima"], mano["piatto"],
                 tuple(g["puntata"] for g in giocatori), tuple(g["fiches"] for g in giocatori))
        if firma != ultimo_mano:
            ultimo_mano = firma
            # Le fiches sono nelle tasche, nelle puntate aperte, nel piatto e
            # (a mano aperta) nel puntino: tutto insieme torna sempre.
            somma = sum(g["fiches"] for g in giocatori)
            cambi = sum(g["cambi"] for g in giocatori)
            # A mano chiusa le puntate sono gia' andate al vincitore e il
            # puntino e' gia' stato pagato: contarli di nuovo sbaglia i conti.
            puntate = 0 if mano["chiusa"] else sum(g["puntata"] for g in giocatori)
            puntino = 0 if mano["chiusa"] else mano["puntino"]
            totale = somma + puntate + mano["piatto"] + puntino
            controlla(esiti, f"lobby da {quanti}: conti conservati mano {mano['numero']}",
                      totale == 10 * quanti + 10 * cambi,
                      f"fiches {somma} + puntate {puntate} + piatto {mano['piatto']} "
                      f"+ puntino {puntino} = {totale} vs {10 * quanti} + 10*{cambi}")
            for g in giocatori:
                controlla(esiti, f"lobby da {quanti}: debito di {g['nome']}",
                          g["debito"] == max(0, -g["fiches"]),
                          f"debito {g['debito']} fiches {g['fiches']}")
            if mano["chiusa"] and not mano["senzaPuntate"] and mano["carteVincenti"]:
                atteso = punti_mano(mano["carteVincenti"])
                controlla(esiti, f"lobby da {quanti}: punto del vincitore mano {mano['numero']}",
                          mano["puntiVincenti"] == atteso,
                          f"{mano['puntiVincenti']} vs {atteso}")

        # ---- mano nuova: carte, punti e puntino ----
        if not mano["chiusa"] and not mano["inDichiarazione"]:
            chiave = (mano["numero"],)
            if chiave not in mani_viste:
                mani_viste.add(chiave)
                attese = misure[mano["numero"] - 1]
                print(f"   mano {mano['numero']}/{mano['maniTotali']} · cartaro {mano['cartaro']}"
                      f" · {attese} carte a testa"
                      + (f" · puntino {mano['puntino']}" if mano["puntino"] else ""))
                for g in giocatori:
                    controlla(esiti, f"lobby da {quanti}: mano {mano['numero']} di {g['nome']}",
                              g["numeroCarte"] == attese,
                              f"{g['numeroCarte']} carte, attese {attese}")
                totale_carte = sum(g["numeroCarte"] for g in giocatori)
                controlla(esiti, f"lobby da {quanti}: carte sul tavolo mano {mano['numero']}",
                          totale_carte == attese * quanti,
                          f"{totale_carte} carte, attese {attese * quanti}")
                atteso_puntino = quanti if attese == 2 else 0
                controlla(esiti, f"lobby da {quanti}: puntino della mano {mano['numero']}",
                          mano["puntino"] == atteso_puntino,
                          f"{mano['puntino']} gettoni, attesi {atteso_puntino}")
                controlla(esiti, f"lobby da {quanti}: punti di {mio['nome']} mano {mano['numero']}",
                          stato["tuoiPunti"] == punti_mano(mio["carte"]),
                          f"API {stato['tuoiPunti']} vs calcolo {punti_mano(mio['carte'])}")

        if stato["finita"]:
            break

        # ---- punto finale, prima dello Stoppone ----
        if stato.get("puntoFinale"):
            controlla(esiti, f"lobby da {quanti}: punto finale prima dello stoppone",
                      bool(stato.get("classificaPunti")) and stato.get("stoppone") is None,
                      str(stato.get("classificaPunti")))
            if not mano.get("chiusa") or not stato["puoiProssimaMano"]:
                controlla(esiti, f"lobby da {quanti}: punto finale, si va allo stoppone", False,
                          "mano non chiusa o prossimo passo non possibile")
                break
            stato_p, corpo_p = api.chiama("POST", f"/api/tavolo/{codice}/prossima-mano", {}, sessione)
            controlla(esiti, f"lobby da {quanti}: punto finale, stoppone partito",
                      stato_p == 200 and corpo_p.get("stoppone") is not None,
                      f"{stato_p} {corpo_p.get('stoppone')}")
            if stato_p != 200:
                break
            mano_corrente = corpo_p
            continue

        # ---- lo Stoppone: una carta alla volta, i bot possono essere lenti ----
        stoppone = stato.get("stoppone")
        if stoppone and not stoppone["finito"]:
            if not stoppone["toccaATe"]:
                # I bot pensano qualche secondo: si aspetta, non e' un errore.
                attesa_bot = 0
                while not stoppone["toccaATe"] and attesa_bot < 30:
                    time.sleep(0.5)
                    stato_b, corpo_b = api.chiama(
                        "GET", f"/api/tavolo/{codice}", None, sessione)
                    if stato_b != 200:
                        break
                    mano_corrente = corpo_b
                    stoppone = corpo_b.get("stoppone") or stoppone
                    attesa_bot += 1
                if not stoppone["toccaATe"]:
                    controlla(esiti, f"lobby da {quanti}: stoppone mai fermo sui bot", False,
                              f"turno di {stoppone['nomeTurno']}")
                    break
            ammesse = stoppone.get("ammesse") or []
            giocata = False
            for indice, ammessa in enumerate(ammesse):
                if not ammessa:
                    continue
                stato_g, corpo_g = api.chiama(
                    "POST", f"/api/tavolo/{codice}/stoppone/gioca", {"indice": indice}, sessione)
                if stato_g == 200:
                    giocata = True
                    controlla(esiti, f"lobby da {quanti}: stoppone, evento a tuo nome",
                              any(e.startswith("Lo Stoppone · " + nome)
                                  for e in corpo_g["eventi"]),
                              str(corpo_g["eventi"][:6]))
                    mano_corrente = corpo_g
                    break
            if not giocata:
                stato_g, corpo_g = api.chiama(
                    "POST", f"/api/tavolo/{codice}/stoppone/passa", {}, sessione)
                controlla(esiti, f"lobby da {quanti}: stoppone, passi tu",
                          stato_g == 200, f"{stato_g} {corpo_g}")
                mano_corrente = corpo_g if stato_g == 200 else None
            if mano_corrente is None:
                break
            continue

        # ---- mano chiusa: si va avanti ----
        if mano["chiusa"]:
            if not stato["puoiProssimaMano"]:
                controlla(esiti, f"lobby da {quanti}: prossima mano possibile", False,
                          "né creatore né cartaro")
                break
            if ultima_chiusa != mano["numero"]:
                ultima_chiusa = mano["numero"]
                if mano["puntino"] > 0:
                    controlla(esiti, f"lobby da {quanti}: puntino assegnato mano {mano['numero']}",
                              mano["vincitorePuntino"] != "" and mano["puntiPuntino"] > 0,
                              f"vincitore {mano['vincitorePuntino']} punti {mano['puntiPuntino']}")
            stato_p, corpo_p = api.chiama("POST", f"/api/tavolo/{codice}/prossima-mano", {}, sessione)
            controlla(esiti, f"lobby da {quanti}: prossima mano dopo la {mano['numero']}",
                      stato_p == 200, f"{stato_p} {corpo_p}")
            if stato_p != 200:
                break
            mano_corrente = corpo_p
            continue

        # ---- dichiarazione ----
        if mano["inDichiarazione"]:
            if stato["puoiDichiarare"]:
                punti = stato["tuoiPunti"]
                stato_a, corpo_a = api.chiama(
                    "POST", f"/api/tavolo/{codice}/dichiara", {"punti": punti}, sessione)
                controlla(esiti, f"lobby da {quanti}: dichiarazione accettata dal server",
                          stato_a == 200, f"{stato_a} {corpo_a}")
                if stato_a == 200:
                    controlla(esiti, f"lobby da {quanti}: evento della dichiarazione",
                              any(e.startswith(nome + " dichiara") for e in corpo_a["eventi"]),
                              str(corpo_a["eventi"][:6]))
                    mano_corrente = corpo_a
                    continue
                break
            if stato["puoiRispondere"]:
                # nel puntino puoiRispondere vuol dire "sei buono": mai contesta
                mossa = "accetta" if mano.get("puntino", 0) > 0 else ("contesta" if stato["puoiContestare"] and rng.random() < 0.7 else "accetta")
                stato_a, corpo_a = api.chiama("POST", f"/api/tavolo/{codice}/{mossa}", {}, sessione)
                controlla(esiti, f"lobby da {quanti}: {mossa} accettato dal server",
                          stato_a == 200, f"{stato_a} {corpo_a}")
                if stato_a == 200:
                    mano_corrente = corpo_a
                    continue
                break
            controlla(esiti, f"lobby da {quanti}: dichiarazione senza turno per te", False,
                      f"dichiarazione {mano['dichiarazione']}")
            break

        # ---- puntate ----
        if stato["toccaATe"]:
            mossa, gettoni = scegli_mossa(rng, stato)
            stato_a, corpo_a = invia_mossa(api, codice, sessione, mossa, gettoni)
            controlla(esiti, f"lobby da {quanti}: {mossa} accettato dal server",
                      stato_a == 200, f"{stato_a} {corpo_a}")
            if stato_a == 200:
                controlla(esiti, f"lobby da {quanti}: evento di {mossa}",
                          any(e.startswith(nome + " ") for e in corpo_a["eventi"]),
                          str(corpo_a["eventi"][:6]))
                mano_corrente = corpo_a
                continue
            break

        controlla(esiti, f"lobby da {quanti}: tavolo mai in stallo", False,
                  f"mano {mano['numero']} fase dichiarazione={mano['inDichiarazione']} "
                  f"toccaATe={stato['toccaATe']}")
        break

    # ---- fine partita ----
    stato_f, finale = api.chiama("GET", f"/api/tavolo/{codice}", sessione=sessione)
    controlla(esiti, f"lobby da {quanti}: partita finita", stato_f == 200 and finale["finita"],
              f"{stato_f} finita={finale and finale['finita']}")
    if stato_f != 200 or not finale["finita"]:
        return codice, None

    controlla(esiti, f"lobby da {quanti}: classifica completa",
              len(finale["classifica"]) == quanti,
              f"{len(finale['classifica'])} righe")
    nomi_posti = {r["nome"] for r in finale["classifica"]}
    controlla(esiti, f"lobby da {quanti}: classifica con tutti i nomi",
              nomi_posti == set(nomi), str(sorted(nomi_posti)))
    if finale.get("stoppone") is None:
        # Senza Stoppone la classifica va per punto finale.
        controlla(esiti, f"lobby da {quanti}: vince {finale['classifica'][0]['nome']}",
                  finale["classifica"][0]["punteggio"] >= finale["classifica"][-1]["punteggio"],
                  str([(r["nome"], r["punteggio"]) for r in finale["classifica"]]))

    stato_r, riepilogo = api.chiama("GET", f"/api/tavolo/{codice}/riepilogo", sessione=sessione)
    controlla(esiti, f"lobby da {quanti}: riepilogo leggibile", stato_r == 200, str(stato_r))
    if stato_r == 200:
        controlla(esiti, f"lobby da {quanti}: piatto distribuito",
                  riepilogo["piatto"] == 0, f"piatto {riepilogo['piatto']}")
        controlla(esiti, f"lobby da {quanti}: mani giocate tutte",
                  riepilogo["numeroMano"] == MANI_TOTALI[quanti],
                  f"{riepilogo['numeroMano']} mani su {MANI_TOTALI[quanti]}")
        somma = sum(r["fiches"] for r in riepilogo["giocatori"])
        cambi = sum(r["cambi"] for r in riepilogo["giocatori"])
        controlla(esiti, f"lobby da {quanti}: conti finali",
                  somma == 10 * quanti + 10 * cambi,
                  f"fiches {somma} vs {10 * quanti} + 10*{cambi}")
        for riga in riepilogo["giocatori"]:
            atteso = 10 - riga["giocati"] + riga["incassati"] + 10 * riga["cambi"]
            controlla(esiti, f"lobby da {quanti}: fiches di {riga['nome']}",
                      riga["fiches"] == atteso, f"{riga['fiches']} vs {atteso}")
            controlla(esiti, f"lobby da {quanti}: debito di {riga['nome']} a fine partita",
                      riga["debito"] == max(0, -riga["fiches"]),
                      f"debito {riga['debito']} fiches {riga['fiches']}")

    # ---- lo Stoppone, se c'era ----
    stoppone = finale.get("stoppone")
    if quanti == 5:
        controlla(esiti, "lobby da 5: stoppone giocato e finito",
                  stoppone is not None and stoppone["finito"],
                  "stoppone assente" if stoppone is None else f"finito={stoppone['finito']}")
        if stoppone is not None and stoppone["finito"]:
            rimaste = {g["nome"]: g["rimaste"] for g in stoppone["giocatori"]}
            pagamenti = {v["nome"]: v["gettoni"] for v in stoppone["pagamenti"]}
            attesi = {n: r // 2 for n, r in rimaste.items()
                      if n != stoppone["vincitore"] and r // 2 > 0}
            controlla(esiti, "lobby da 5: pagamenti dello stoppone",
                      pagamenti == attesi,
                      f"pagati {pagamenti}, attesi {attesi} con carte {rimaste}")
            controlla(esiti, "lobby da 5: vince chi e' senza carte",
                      rimaste[stoppone["vincitore"]] == 0,
                      f"{stoppone['vincitore']} con {rimaste[stoppone['vincitore']]} carte")
            controlla(esiti, "lobby da 5: classifica dello stoppone",
                      finale["classifica"][0]["nome"] == stoppone["vincitore"],
                      f"primo {finale['classifica'][0]['nome']}, "
                      f"vincitore {stoppone['vincitore']}")

    risultato = {
        "codice": codice,
        "giocatori": quanti,
        "nomi": nomi,
        "mani_totali": MANI_TOTALI[quanti],
        "mani_giocate": riepilogo["numeroMano"] if stato_r == 200 else None,
        "vincitore": finale["classifica"][0]["nome"],
        "classifica": finale["classifica"],
        "riepilogo": riepilogo,
        "stoppone": stoppone,
        "eventi_finali": finale["eventi"][:12],
    }
    return codice, risultato


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", default="http://localhost:8080")
    parser.add_argument("--seed", type=int, default=20261214)
    parser.add_argument("--out", default="docs/simulazione-lobby.json")
    parser.add_argument("--lobby", type=int, nargs="*", default=[4, 5, 6, 7, 8])
    args = parser.parse_args()

    api = Api(args.base)
    esiti = []
    partite = {}
    for indice, quanti in enumerate(args.lobby):
        rng = random.Random(args.seed + quanti)
        codice, risultato = gioca_lobby(api, esiti, quanti, rng, partite)
        partite[str(quanti)] = risultato

    problemi = [e for e in esiti if not e["ok"]]
    Path(args.out).write_text(
        json.dumps({"base": args.base, "seed": args.seed, "controlli": len(esiti),
                    "problemi": problemi, "partite": partite},
                   indent=2, ensure_ascii=False),
        encoding="utf-8",
    )
    print()
    for quanti in args.lobby:
        partita = partite.get(str(quanti))
        if partita is None:
            print(f"{quanti} giocatori: partita non finita")
            continue
        print(f"{quanti} giocatori: {partita['mani_giocate']} mani, "
              f"vince {partita['vincitore']}, "
              f"{'stoppone sì' if partita['stoppone'] else 'stoppone no'}")
    print(f"\n{len(problemi)} problemi su {len(esiti)} controlli")
    if problemi:
        sys.exit(1)


if __name__ == "__main__":
    main()
