# Regole della stoppa

Regole del tavolo come concordate, e come sono implementate in
`backend/src/main/java/it/stoppa/backend/game/`.

## Tavolo e mazzo

- Da **4 a 8 giocatori**.
- Mazzo di **40 carte napoletane** (denari, coppe, spade, bastoni: asso, 2-7, fante,
  cavallo, re).
- Le carte si distribuiscono tutte, in modo che ognuno abbia lo stesso numero di
  carte. Se 40 non si divide per il numero di giocatori, si scartano tante carte
  quante il resto, **scegliendo le figure** (le meno preziose).
- Le carte di ogni giocatore si dividono in mani da **massimo 3 carte**:

  | Giocatori | Carte a testa | Mani | Scarti |
  | --------- | ------------- | ---- | ------ |
  | 4         | 10            | 3+3+3+1 | 0   |
  | 5         | 8             | 3+3+2   | 0   |
  | 6         | 6             | 3+3     | 4   |
  | 7         | 5             | 3+2     | 5   |
  | 8         | 5             | 3+2     | 0   |

- Nessuno puo' avere piu' di tre carte dello stesso seme.

## Valori delle carte (primiera)

| Carta | Punti | Carta | Punti |
| ----- | ----- | ----- | ----- |
| Figura (fante, cavallo, re) | 10 | Asso | 16 |
| 2 | 12 | 6 | 18 |
| 3 | 13 | 7 | 21 |
| 4 | 14 | | |
| 5 | 15 | | |

## Punto

Il punto di una mano e' il migliore tra:

- la somma delle carte **dello stesso seme** (al massimo tre carte per seme), e
- la **singola carta di valore piu' alto** tra semi diversi.

Il massimo e' **55**: 7 + 6 + asso dello stesso seme.

Alla fine della partita le carte di tutte le mani di ogni giocatore si mettono
insieme e si rifa' il punto con lo stesso criterio: vince chi totalizza piu' punti.

## Puntate

- Ogni giocatore parte con **10 gettoni**.
- All'inizio della partita ognuno mette **1 gettone nel piatto del tavolo** (una
  sola volta, non a ogni mano): restano quindi **9 gettoni spendibili** a testa,
  piu' quelli che arrivano dalle mani vinte.
- Ogni mano ha il suo giro di puntate. Apre il **cartaro**, poi si gira in senso
  orario; il cartaro ruota a ogni mano.
- Nel proprio turno si puo':
  - **passare**: si esce dalla mano perdendo quello che si e' gia' messo;
  - **vedere**: si pareggia la puntata piu' alta;
  - **puntare**: si alza la posta, da 1 a **10 gettoni**.
- Il giro si chiude quando tutti quelli rimasti in gioco hanno messo lo stesso
  numero di gettoni, oppure quando ne resta uno solo. Chi pareggia blocca i
  rilanci: si girano le carte e si vede chi ha vinto.
- **Chi vince** prende le puntate di tutti e **1 gettone dal piatto**.
- Se in una mano **non punta nessuno**, il gettone del tavolo va al **cartaro**.
- Si puo' puntare **a debito**: i gettoni mancanti vanno al vincitore. Quando un
  giocatore resta senza gettoni scatta il **cambio automatico da 10**, che copre
  quello che deve.

## Turno a tempo

Chi non muove entro il tempo del turno (45 secondi, al massimo 60) si vede giocare
la mossa dal server: **passa** nelle puntate, **dice il vero** se deve dichiarare,
**accetta** se deve rispondere, **passa** nello Stoppone. Il registro scrive il
nome e «tempo scaduto», così gli altri sanno che non era una scelta.

## Puntino

Nelle mani con **due carte a testa** (con 5, 7 o 8 giocatori è l'ultima mano)
ognuno mette automaticamente **1 gettone in un piatto a parte**, il puntino.
Alla chiusura della mano il puntino va a chi ha il **punto più alto** con le due
carte: due carte dello stesso seme si sommano, due carte di semi diversi valgono
la più alta. A parità vince chi parla prima nell'ordine della mano (il cartaro).

Il puntino si paga anche se poi si passa, e si può vincere anche dopo aver
passato. Alla chiusura ognuno annuncia il proprio punto in ordine; chi non
supera quello già detto risponde «sei buono», così non scopre le carte. Il
gettone del puntino è compreso nelle fiches giocate e in quelle vinte.

## Cosa si vede

- Le carte di chi non vince **non si mostrano mai**, neanche a fine partita: si
  vedono solo le carte vincenti di ogni mano.
- Del vincitore si mostrano **solo le carte che fanno il punto**: se su tre carte
  ne bastano due, la terza resta coperta.
- Ognuno vede **sempre i propri gettoni e i propri cambi** nel pannello **Info**,
  aggiornato a ogni mossa. Gli altri vedono i gettoni e i cambi di un giocatore
  solo se lui sceglie di mostrarli: con il pulsante **Mostra/Copri** i gettoni
  degli altri restano coperti.
- Chi crea la lobby ha un **riepilogo sempre aggiornato** di gettoni, debiti,
  piatto e punto di ogni giocatore. L'API c'e' (`GET /api/tavolo/{codice}/riepilogo`,
  riservata a chi crea la stanza), **l'interfaccia no**: il riepilogo non e' ancora
  mostrato nel tavolo.

## Lo Stoppone (opzione, solo in cinque)

Prima di avviare una stanza da **cinque posti** si puo' accendere **Lo
Stoppone**. Si gioca solo con **cinque partecipanti**: se i posti non sono
cinque, l'opzione si spegne da sola e la partita parte senza. E' un gioco a parte, con le regole della stoppata ma senza semi:
si gioca dopo l'ultima mano, con le **otto carte raccolte** da ogni giocatore.

- Parte il **cartaro dell'ultima mano** e si gira in senso orario.
- Chi apre sceglie una carta qualsiasi. Poi butta **tutte le carte in scala**
  che ha in mano, una dopo l'altra, senza badare al seme.
- La scala sale: asso, 2, 3, 4, 5, 6, 7, fante, cavallo, re.
- Quando la scala si rompe, il turno passa. Il giocatore dopo prova a
  proseguire dal valore mancante. Se hanno passato tutti, la scala si riapre
  da chi ha giocato l'ultima carta.
- Il **re chiude** la scala: chi lo gioca apre subito una scala nuova, da dove
  vuole.
- Dopo un **asso** si puo' giocare un altro asso, oltre al due. Vale solo per
  gli assi.
- Chi ha **tre 2** e' eliminato.
- Vince chi resta **senza carte**. Gli altri pagano **un gettone ogni due
  carte rimaste**, per difetto: con cinque carte si pagano due gettoni.
- Il gettone del piatto e i gettoni pagati dagli altri vanno al vincitore.

## Fine partita e giro piantato

La partita non si ferma a comando: si **pianta il giro**. Chiunque puo' farlo,
anche a metà mano.

- Da quel momento la mano in corso **si chiude con tutti i suoi turni**: chi ha
  aperto il giro gioca per primo e la mano finisce quando ha giocato chi sta
  subito prima di lui nell'ordine del tavolo.
- Solo dopo la mano la partita finisce: senza lo Stoppone si chiude da sola a
  fine mano, non serve premere altro.
- Con lo Stoppone acceso il giro non si pianta: la partita finisce dopo lo
  Stoppone, che ha bisogno delle otto carte raccolte.

## Esportazione

Il riepilogo con gettoni, cambi, debiti e punto si esporta **solo a partita
finita**, dalla schermata finale. Durante la partita non c'e' nessun export: i
propri gettoni si controllano nel pannello **Info**.

## Punto finale

Le carte restanti nel piatto vanno a chi ha il punto piu' alto. A parita' di
punto vince chi ha puntato per primo nella mano; a parita' nella classifica
finale vince chi sta prima nell'ordine del tavolo.
