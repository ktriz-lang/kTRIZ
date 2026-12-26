package dev.ktriz.report

import dev.ktriz.analysis.toMarkdown
import dev.ktriz.analysis.toText
import dev.ktriz.cause.causeAnalysis
import dev.ktriz.core.TextLanguage
import dev.ktriz.function.trimmingAnalysis
import kotlin.test.Test
import kotlin.test.assertEquals

/** The reports of [fixtureAnalysis], recorded with the JVM-only code before the move to multiplatform. */
class ReportGoldenTest {
    @Test
    fun analysisText() {
        assertEquals(ANALYSIS_TEXT_EN, fixtureAnalysis().toText(TextLanguage.EN))
        assertEquals(ANALYSIS_TEXT_DE, fixtureAnalysis().toText(TextLanguage.DE))
    }

    @Test
    fun analysisMarkdown() {
        assertEquals(ANALYSIS_MARKDOWN_EN, fixtureAnalysis().toMarkdown(TextLanguage.EN))
        assertEquals(ANALYSIS_MARKDOWN_DE, fixtureAnalysis().toMarkdown(TextLanguage.DE))
    }

    @Test
    fun trimmingReport() {
        assertEquals(TRIMMING_EN, fixtureModel().trimmingAnalysis(keep = setOf("Wasser")).toText(TextLanguage.EN))
        assertEquals(TRIMMING_DE, fixtureModel().trimmingAnalysis(keep = setOf("Wasser")).toText(TextLanguage.DE))
    }

    @Test
    fun causeChainReport() {
        assertEquals(CAUSE_EN, fixtureChain().causeAnalysis().toText(TextLanguage.EN))
        assertEquals(CAUSE_DE, fixtureChain().causeAnalysis().toText(TextLanguage.DE))
    }
}

private const val ANALYSIS_TEXT_EN =
    """TRIZ analysis: Halter [zu schwer]

Problem
  1. Zu schwer.
    # Muss trotzdem stabil bleiben & dicht sein.

Function model
  Components:
    - Pumpe
    - Filter
    - Ventil
    - Halter <1>
    - Wasser
  Functions:
    - Pumpe --fördert--> Wasser [useful]
    - Ventil --stoppt--> Wasser [useful]
    - Filter --reinigt--> Wasser [insufficient]
    - Filter --bremst--> Wasser [harmful]
    - Pumpe --drückt--> Ventil [excessive]
    - Halter <1> --hält--> Filter [useful]

Cause chain
  Target: Seal *leaks*
    any of these is enough (OR): C1, C2
  C1. 1. Seal is worn
    chain ends: not examined further
  C2. Seal seat is cracked
    all of these are needed (AND): C3, C4
  C3. Water expands when it freezes
    chain ends: natural phenomenon
  C4. Budget for a heater
    chain ends: beyond the control of the project
  Which of these is a key disadvantage?
  These do not break it alone, because another cause remains (OR):
    C1. Why does "1. Seal is worn" occur? The chain was not examined further here.
    C2. Can "Seal seat is cracked" be eliminated directly, even if its causes remain?
    C3. "Water expands when it freezes" is a natural phenomenon. Can its effect be prevented instead?
    C4. Is "Budget for a heater" really beyond the control of the project? If so, which of its effects can be eliminated?

Technical contradictions
  1. Improving: #1 Weight of moving object
     Worsening: #14 Strength
     Recommended principles:
       #28 Mechanics substitution: Replace mechanical action with sensory signals or with electric, magnetic and other fields.
       #27 Cheap short-living objects: Replace one expensive durable object with many cheap ones and accept a shorter life.
       #18 Mechanical vibration: Set the object oscillating and choose the frequency to suit the task, up to ultrasound.
       #40 Composite materials: Replace a uniform material with a composite whose components complement each other.
  2. Improving: #1 Weight of moving object
     Worsening: #2 Weight of stationary object
     No recommendation: the classical contradiction matrix leaves this cell empty.
  Questions where a matrix cell is empty (no. 2):
    - Can the conflict be stated as a physical contradiction (one property, two opposite states)?
    - Do neighbouring engineering parameters describe the conflict differently ('ktriz list parameters')?
    - What if the other side were the one to improve? That is a different question and a different cell.

Physical contradictions
  1. Element: Wand
     Property: Dicke
     State: dünn (because: Gewicht)
     Opposite state: dick (because: Stabilität)
     Separation: Separation in space
  2. Element: e
     Property: p
     State: x
     Opposite state: y
     Separation: -
  Questions to check for all four separation principles (catalogue order, not ranked):
    - Separation in space: Are the two states needed in different places? [chosen for no. 1]
    - Separation in time: Are they needed at different times?
    - Separation upon condition (in relation): Are they needed under different conditions or in different relations?
    - Separation on system level (parts and whole): Can the whole have one state and its parts the other?

Su-Field models
  1. S1: Teil
     S2: Werkzeug
     Field: Thermal
     Quality: harmful
  2. S1: Teil
     S2: -
     Field: -
     Quality: incomplete
  3. S1: Teil
     S2: Werkzeug
     Field: -
     Quality: incomplete
  4. S1: Teil
     S2: -
     Field: Mechanical
     Quality: incomplete

Extended Su-Field models
  1. Chain Su-Field model
     S1: Werkstück
     S2: Scheibe
     S3: Spindel
     S2 acts on S1 through F1 (Mechanical): insufficient
     S3 acts on S2 through F2 (Electric): complete
  2. Double Su-Field model
     S1: Werkstück
     S2: Scheibe
     S2 acts on S1 through F1 (Mechanical): insufficient
     S2 acts on S1 through F2 (Magnetic): complete
  Which of the 76 standard solutions are worth reading for these Su-Field models? None is selected here. The five classes ('ktriz list solutions' lists them all):
    - Class 1: Building and destruction of Su-Fields
    - Class 2: Development of Su-Fields
    - Class 3: Transition to the supersystem and to the micro-level
    - Class 4: Standard solutions for measuring and detecting
    - Class 5: Application strategies for standard solutions

Solution ideas
  1. Rippen
     Answers: Technical contradiction 1
     Source: Inventive principle #1 Segmentation: Split the object into independent parts so that each one can be handled on its own.
     Note: billig | schnell
  2. Zonen
     Answers: Physical contradiction 1
     Source: Separation principle #1 Separation in space
  3. Standard
     Source: Standard solution 1.1.1 Complete an incomplete model. If there is only an object S1, add a second object S2 and an interaction (field) F.
  4. - frei
     Note: ohne Ursprung"""

private const val ANALYSIS_TEXT_DE =
    """TRIZ-Analyse: Halter [zu schwer]

Problem
  1. Zu schwer.
    # Muss trotzdem stabil bleiben & dicht sein.

Funktionsmodell
  Komponenten:
    - Pumpe
    - Filter
    - Ventil
    - Halter <1>
    - Wasser
  Funktionen:
    - Pumpe --fördert--> Wasser [nützlich]
    - Ventil --stoppt--> Wasser [nützlich]
    - Filter --reinigt--> Wasser [unzureichend]
    - Filter --bremst--> Wasser [schädlich]
    - Pumpe --drückt--> Ventil [übermäßig]
    - Halter <1> --hält--> Filter [nützlich]

Ursachenkette
  Ziel-Nachteil: Seal *leaks*
    jede für sich genügt (ODER): C1, C2
  C1. 1. Seal is worn
    Ende der Kette: nicht weiter untersucht
  C2. Seal seat is cracked
    alle zusammen (UND): C3, C4
  C3. Water expands when it freezes
    Ende der Kette: Naturphänomen
  C4. Budget for a heater
    Ende der Kette: außerhalb der Kontrolle des Projekts
  Welche davon ist ein Schlüsselnachteil?
  Diese unterbrechen sie nicht allein, weil eine andere Ursache bleibt (ODER):
    C1. Warum tritt „1. Seal is worn“ auf? Die Kette wurde hier nicht weiter untersucht.
    C2. Lässt sich „Seal seat is cracked“ direkt beseitigen, auch wenn die Ursachen davon bestehen bleiben?
    C3. „Water expands when it freezes“ ist ein Naturphänomen. Lässt sich stattdessen die Wirkung verhindern?
    C4. Liegt „Budget for a heater“ wirklich außerhalb der Kontrolle des Projekts? Falls ja, welche der Wirkungen davon lassen sich beseitigen?

Technische Widersprüche
  1. Verbessert: #1 Gewicht eines beweglichen Objekts
     Verschlechtert: #14 Festigkeit
     Empfohlene Prinzipien:
       #28 Ersetzen mechanischer Wirkprinzipien: Mechanische Wirkung durch Sinnesreize oder durch elektrische, magnetische und andere Felder ersetzen.
       #27 Billige Kurzlebigkeit: Ein teures, langlebiges Objekt durch viele billige ersetzen und eine kürzere Lebensdauer hinnehmen.
       #18 Mechanische Schwingungen: Das Objekt in Schwingung versetzen und die Frequenz passend wählen, bis hin zum Ultraschall.
       #40 Verbundwerkstoffe: Einen einheitlichen Werkstoff durch einen Verbund ersetzen, dessen Bestandteile sich ergänzen.
  2. Verbessert: #1 Gewicht eines beweglichen Objekts
     Verschlechtert: #2 Gewicht eines unbeweglichen Objekts
     Keine Empfehlung: Die klassische Widerspruchsmatrix lässt diese Zelle leer.
  Fragen zu leeren Matrixzellen (Nr. 2):
    - Lässt sich der Konflikt als physikalischer Widerspruch fassen (eine Eigenschaft, zwei entgegengesetzte Zustände)?
    - Beschreiben benachbarte Parameter den Konflikt anders ('ktriz list parameters --lang de')?
    - Was wäre, wenn die andere Seite verbessert werden sollte? Das ist eine andere Frage und eine andere Zelle.

Physikalische Widersprüche
  1. Element: Wand
     Eigenschaft: Dicke
     Zustand: dünn (weil: Gewicht)
     Gegenzustand: dick (weil: Stabilität)
     Separation: Trennung im Raum
  2. Element: e
     Eigenschaft: p
     Zustand: x
     Gegenzustand: y
     Separation: -
  Prüffragen zu allen vier Separationsprinzipien (Katalogreihenfolge, keine Rangfolge):
    - Trennung im Raum: Werden die beiden Zustände an verschiedenen Orten gebraucht? [gewählt bei Nr. 1]
    - Trennung in der Zeit: Werden sie zu verschiedenen Zeiten gebraucht?
    - Trennung durch Bedingungswechsel: Werden sie unter verschiedenen Bedingungen oder in verschiedenen Beziehungen gebraucht?
    - Trennung auf Systemebene (Teil und Ganzes): Kann das Ganze den einen Zustand haben und seine Teile den anderen?

Stoff-Feld-Modelle
  1. S1: Teil
     S2: Werkzeug
     Feld: Thermisch
     Qualität: schädlich
  2. S1: Teil
     S2: -
     Feld: -
     Qualität: unvollständig
  3. S1: Teil
     S2: Werkzeug
     Feld: -
     Qualität: unvollständig
  4. S1: Teil
     S2: -
     Feld: Mechanisch
     Qualität: unvollständig

Erweiterte Stoff-Feld-Modelle
  1. Verkettetes Stoff-Feld-Modell
     S1: Werkstück
     S2: Scheibe
     S3: Spindel
     S2 wirkt über F1 (Mechanisch) auf S1: unzureichend
     S3 wirkt über F2 (Elektrisch) auf S2: vollständig
  2. Doppeltes Stoff-Feld-Modell
     S1: Werkstück
     S2: Scheibe
     S2 wirkt über F1 (Mechanisch) auf S1: unzureichend
     S2 wirkt über F2 (Magnetisch) auf S1: vollständig
  Welche der 76 Standardlösungen lohnen für diese Stoff-Feld-Modelle einen Blick? Hier wird keine ausgewählt. Die fünf Klassen ('ktriz list solutions --lang de' listet alle):
    - Klasse 1: Aufbau und Zerstörung von Stoff-Feld-Modellen
    - Klasse 2: Entwicklung von Stoff-Feld-Modellen
    - Klasse 3: Übergang zum Supersystem und zur Mikroebene
    - Klasse 4: Standardlösungen für Messen und Erkennen
    - Klasse 5: Anwendungsstrategien der Standardlösungen

Lösungsideen
  1. Rippen
     Antwort auf: Technischer Widerspruch 1
     Herkunft: Erfinderisches Prinzip #1 Segmentierung: Das Objekt in unabhängige Teile gliedern, die sich einzeln handhaben lassen.
     Notiz: billig | schnell
  2. Zonen
     Antwort auf: Physikalischer Widerspruch 1
     Herkunft: Separationsprinzip #1 Trennung im Raum
  3. Standard
     Herkunft: Standardlösung 1.1.1 Complete an incomplete model. If there is only an object S1, add a second object S2 and an interaction (field) F.
  4. - frei
     Notiz: ohne Ursprung"""

private const val ANALYSIS_MARKDOWN_EN =
    """# TRIZ analysis: Halter \[zu schwer\]

## Problem

1\. Zu schwer.
\# Muss trotzdem stabil bleiben \& dicht sein.

## Function model

**Components**

- Pumpe
- Filter
- Ventil
- Halter \<1\>
- Wasser

**Functions**

- Pumpe → fördert → Wasser (useful)
- Ventil → stoppt → Wasser (useful)
- Filter → reinigt → Wasser (insufficient)
- Filter → bremst → Wasser (harmful)
- Pumpe → drückt → Ventil (excessive)
- Halter \<1\> → hält → Filter (useful)

## Cause chain

- Target: Seal \*leaks\* — any of these is enough (OR): C1, C2
- C1: 1\. Seal is worn — chain ends: not examined further
- C2: Seal seat is cracked — all of these are needed (AND): C3, C4
- C3: Water expands when it freezes — chain ends: natural phenomenon
- C4: Budget for a heater — chain ends: beyond the control of the project

**Which of these is a key disadvantage?**

These do not break it alone, because another cause remains (OR):

- C1: Why does "1\. Seal is worn" occur? The chain was not examined further here.
- C2: Can "Seal seat is cracked" be eliminated directly, even if its causes remain?
- C3: "Water expands when it freezes" is a natural phenomenon. Can its effect be prevented instead?
- C4: Is "Budget for a heater" really beyond the control of the project? If so, which of its effects can be eliminated?

## Technical contradictions

### Contradiction 1

- Improving: #1 Weight of moving object
- Worsening: #14 Strength
- Recommended principles:
  - #28 Mechanics substitution: Replace mechanical action with sensory signals or with electric, magnetic and other fields.
  - #27 Cheap short-living objects: Replace one expensive durable object with many cheap ones and accept a shorter life.
  - #18 Mechanical vibration: Set the object oscillating and choose the frequency to suit the task, up to ultrasound.
  - #40 Composite materials: Replace a uniform material with a composite whose components complement each other.

### Contradiction 2

- Improving: #1 Weight of moving object
- Worsening: #2 Weight of stationary object
- No recommendation: the classical contradiction matrix leaves this cell empty.

**Questions where a matrix cell is empty (no. 2):**

- Can the conflict be stated as a physical contradiction (one property, two opposite states)?
- Do neighbouring engineering parameters describe the conflict differently ('ktriz list parameters')?
- What if the other side were the one to improve? That is a different question and a different cell.

## Physical contradictions

### Physical contradiction 1

- Element: Wand
- Property: Dicke
- State: dünn (because: Gewicht)
- Opposite state: dick (because: Stabilität)
- Separation: Separation in space

### Physical contradiction 2

- Element: e
- Property: p
- State: x
- Opposite state: y
- Separation: \-

**Questions to check for all four separation principles (catalogue order, not ranked):**

- Separation in space: Are the two states needed in different places? [chosen for no. 1]
- Separation in time: Are they needed at different times?
- Separation upon condition (in relation): Are they needed under different conditions or in different relations?
- Separation on system level (parts and whole): Can the whole have one state and its parts the other?

## Su-Field models

### Su-Field 1

- S1: Teil
- S2: Werkzeug
- Field: Thermal
- Quality: harmful

### Su-Field 2

- S1: Teil
- S2: \-
- Field: \-
- Quality: incomplete

### Su-Field 3

- S1: Teil
- S2: Werkzeug
- Field: \-
- Quality: incomplete

### Su-Field 4

- S1: Teil
- S2: \-
- Field: Mechanical
- Quality: incomplete

## Extended Su-Field models

### Chain Su-Field model 1

- S1: Werkstück
- S2: Scheibe
- S3: Spindel
- S2 acts on S1 through F1 (Mechanical): insufficient
- S3 acts on S2 through F2 (Electric): complete

### Double Su-Field model 2

- S1: Werkstück
- S2: Scheibe
- S2 acts on S1 through F1 (Mechanical): insufficient
- S2 acts on S1 through F2 (Magnetic): complete

**Which of the 76 standard solutions are worth reading for these Su-Field models? None is selected here. The five classes ('ktriz list solutions' lists them all):**

- Class 1: Building and destruction of Su-Fields
- Class 2: Development of Su-Fields
- Class 3: Transition to the supersystem and to the micro-level
- Class 4: Standard solutions for measuring and detecting
- Class 5: Application strategies for standard solutions

## Solution ideas

### Rippen

- Answers: Technical contradiction 1
- Source: Inventive principle #1 Segmentation: Split the object into independent parts so that each one can be handled on its own.

Note:

billig \| schnell

### Zonen

- Answers: Physical contradiction 1
- Source: Separation principle #1 Separation in space

### Standard

- Source: Standard solution 1.1.1 Complete an incomplete model. If there is only an object S1, add a second object S2 and an interaction (field) F.

### \- frei

Note:

ohne Ursprung"""

private const val ANALYSIS_MARKDOWN_DE =
    """# TRIZ-Analyse: Halter \[zu schwer\]

## Problem

1\. Zu schwer.
\# Muss trotzdem stabil bleiben \& dicht sein.

## Funktionsmodell

**Komponenten**

- Pumpe
- Filter
- Ventil
- Halter \<1\>
- Wasser

**Funktionen**

- Pumpe → fördert → Wasser (nützlich)
- Ventil → stoppt → Wasser (nützlich)
- Filter → reinigt → Wasser (unzureichend)
- Filter → bremst → Wasser (schädlich)
- Pumpe → drückt → Ventil (übermäßig)
- Halter \<1\> → hält → Filter (nützlich)

## Ursachenkette

- Ziel-Nachteil: Seal \*leaks\* — jede für sich genügt (ODER): C1, C2
- C1: 1\. Seal is worn — Ende der Kette: nicht weiter untersucht
- C2: Seal seat is cracked — alle zusammen (UND): C3, C4
- C3: Water expands when it freezes — Ende der Kette: Naturphänomen
- C4: Budget for a heater — Ende der Kette: außerhalb der Kontrolle des Projekts

**Welche davon ist ein Schlüsselnachteil?**

Diese unterbrechen sie nicht allein, weil eine andere Ursache bleibt (ODER):

- C1: Warum tritt „1\. Seal is worn“ auf? Die Kette wurde hier nicht weiter untersucht.
- C2: Lässt sich „Seal seat is cracked“ direkt beseitigen, auch wenn die Ursachen davon bestehen bleiben?
- C3: „Water expands when it freezes“ ist ein Naturphänomen. Lässt sich stattdessen die Wirkung verhindern?
- C4: Liegt „Budget for a heater“ wirklich außerhalb der Kontrolle des Projekts? Falls ja, welche der Wirkungen davon lassen sich beseitigen?

## Technische Widersprüche

### Widerspruch 1

- Verbessert: #1 Gewicht eines beweglichen Objekts
- Verschlechtert: #14 Festigkeit
- Empfohlene Prinzipien:
  - #28 Ersetzen mechanischer Wirkprinzipien: Mechanische Wirkung durch Sinnesreize oder durch elektrische, magnetische und andere Felder ersetzen.
  - #27 Billige Kurzlebigkeit: Ein teures, langlebiges Objekt durch viele billige ersetzen und eine kürzere Lebensdauer hinnehmen.
  - #18 Mechanische Schwingungen: Das Objekt in Schwingung versetzen und die Frequenz passend wählen, bis hin zum Ultraschall.
  - #40 Verbundwerkstoffe: Einen einheitlichen Werkstoff durch einen Verbund ersetzen, dessen Bestandteile sich ergänzen.

### Widerspruch 2

- Verbessert: #1 Gewicht eines beweglichen Objekts
- Verschlechtert: #2 Gewicht eines unbeweglichen Objekts
- Keine Empfehlung: Die klassische Widerspruchsmatrix lässt diese Zelle leer.

**Fragen zu leeren Matrixzellen (Nr. 2):**

- Lässt sich der Konflikt als physikalischer Widerspruch fassen (eine Eigenschaft, zwei entgegengesetzte Zustände)?
- Beschreiben benachbarte Parameter den Konflikt anders ('ktriz list parameters --lang de')?
- Was wäre, wenn die andere Seite verbessert werden sollte? Das ist eine andere Frage und eine andere Zelle.

## Physikalische Widersprüche

### Physikalischer Widerspruch 1

- Element: Wand
- Eigenschaft: Dicke
- Zustand: dünn (weil: Gewicht)
- Gegenzustand: dick (weil: Stabilität)
- Separation: Trennung im Raum

### Physikalischer Widerspruch 2

- Element: e
- Eigenschaft: p
- Zustand: x
- Gegenzustand: y
- Separation: \-

**Prüffragen zu allen vier Separationsprinzipien (Katalogreihenfolge, keine Rangfolge):**

- Trennung im Raum: Werden die beiden Zustände an verschiedenen Orten gebraucht? [gewählt bei Nr. 1]
- Trennung in der Zeit: Werden sie zu verschiedenen Zeiten gebraucht?
- Trennung durch Bedingungswechsel: Werden sie unter verschiedenen Bedingungen oder in verschiedenen Beziehungen gebraucht?
- Trennung auf Systemebene (Teil und Ganzes): Kann das Ganze den einen Zustand haben und seine Teile den anderen?

## Stoff-Feld-Modelle

### Stoff-Feld-Modell 1

- S1: Teil
- S2: Werkzeug
- Feld: Thermisch
- Qualität: schädlich

### Stoff-Feld-Modell 2

- S1: Teil
- S2: \-
- Feld: \-
- Qualität: unvollständig

### Stoff-Feld-Modell 3

- S1: Teil
- S2: Werkzeug
- Feld: \-
- Qualität: unvollständig

### Stoff-Feld-Modell 4

- S1: Teil
- S2: \-
- Feld: Mechanisch
- Qualität: unvollständig

## Erweiterte Stoff-Feld-Modelle

### Verkettetes Stoff-Feld-Modell 1

- S1: Werkstück
- S2: Scheibe
- S3: Spindel
- S2 wirkt über F1 (Mechanisch) auf S1: unzureichend
- S3 wirkt über F2 (Elektrisch) auf S2: vollständig

### Doppeltes Stoff-Feld-Modell 2

- S1: Werkstück
- S2: Scheibe
- S2 wirkt über F1 (Mechanisch) auf S1: unzureichend
- S2 wirkt über F2 (Magnetisch) auf S1: vollständig

**Welche der 76 Standardlösungen lohnen für diese Stoff-Feld-Modelle einen Blick? Hier wird keine ausgewählt. Die fünf Klassen ('ktriz list solutions --lang de' listet alle):**

- Klasse 1: Aufbau und Zerstörung von Stoff-Feld-Modellen
- Klasse 2: Entwicklung von Stoff-Feld-Modellen
- Klasse 3: Übergang zum Supersystem und zur Mikroebene
- Klasse 4: Standardlösungen für Messen und Erkennen
- Klasse 5: Anwendungsstrategien der Standardlösungen

## Lösungsideen

### Rippen

- Antwort auf: Technischer Widerspruch 1
- Herkunft: Erfinderisches Prinzip #1 Segmentierung: Das Objekt in unabhängige Teile gliedern, die sich einzeln handhaben lassen.

Notiz:

billig \| schnell

### Zonen

- Antwort auf: Physikalischer Widerspruch 1
- Herkunft: Separationsprinzip #1 Trennung im Raum

### Standard

- Herkunft: Standardlösung 1.1.1 Complete an incomplete model. If there is only an object S1, add a second object S2 and an interaction (field) F.

### \- frei

Notiz:

ohne Ursprung"""

private const val TRIMMING_EN =
    """Trimming analysis: 4 candidates, 1 kept
Questions to answer, not decisions. Each candidate is examined on its own.
Kept: Wasser

1. Filter (2 flawed functions: 1 harmful, 1 insufficient)
   Needs a new carrier:
     Filter --reinigt--> Wasser [insufficient]
       A: Wasser is kept. Is "reinigt Wasser" no longer needed all the same?
       B: Can Wasser take over "reinigt" on itself?
       C: Can another remaining component take over "reinigt Wasser"?
          - Pumpe (already acts on Wasser)
          - Ventil (already acts on Wasser)
   Falls away with it:
     Filter --bremst--> Wasser [harmful]
     Halter <1> --hält--> Filter [useful]

2. Pumpe (1 flawed function: 1 excessive)
   Needs a new carrier:
     Pumpe --fördert--> Wasser [useful]
       A: Wasser is kept. Is "fördert Wasser" no longer needed all the same?
       B: Can Wasser take over "fördert" on itself?
       C: Can another remaining component take over "fördert Wasser"?
          - Filter (already acts on Wasser)
          - Ventil (already acts on Wasser)
     Pumpe --drückt--> Ventil [excessive]
       A: Is "drückt Ventil" no longer needed, for example because Ventil is removed too?
       B: Can Ventil take over "drückt" on itself?
       C: Can another remaining component take over "drückt Ventil"?
          - no hint in the model; other components, also from outside the model, may do

3. Ventil (0 flawed functions)
   Needs a new carrier:
     Ventil --stoppt--> Wasser [useful]
       A: Wasser is kept. Is "stoppt Wasser" no longer needed all the same?
       B: Can Wasser take over "stoppt" on itself?
       C: Can another remaining component take over "stoppt Wasser"?
          - Pumpe (already acts on Wasser)
          - Filter (already acts on Wasser)
   Falls away with it:
     Pumpe --drückt--> Ventil [excessive]

4. Halter <1> (0 flawed functions)
   Needs a new carrier:
     Halter <1> --hält--> Filter [useful]
       A: Is "hält Filter" no longer needed, for example because Filter is removed too?
       B: Can Filter take over "hält" on itself?
       C: Can another remaining component take over "hält Filter"?
          - no hint in the model; other components, also from outside the model, may do"""

private const val TRIMMING_DE =
    """Trimming-Analyse: 4 Kandidaten, 1 Komponente behalten
Fragen zum Beantworten, keine Entscheidungen. Jeder Kandidat wird für sich geprüft.
Behalten: Wasser

1. Filter (2 mangelhafte Funktionen: 1 schädlich, 1 unzureichend)
   Braucht einen neuen Funktionsträger:
     Filter --reinigt--> Wasser [unzureichend]
       A: Die Komponente „Wasser“ wird behalten. Wird die Funktion „reinigt“ an ihr trotzdem nicht mehr gebraucht?
       B: Kann die Komponente „Wasser“ die Funktion „reinigt“ an sich selbst übernehmen?
       C: Kann eine andere verbleibende Komponente die Funktion „reinigt“ an „Wasser“ übernehmen?
          - Pumpe (bereits eine Funktion an „Wasser“)
          - Ventil (bereits eine Funktion an „Wasser“)
   Entfällt mit der Komponente:
     Filter --bremst--> Wasser [schädlich]
     Halter <1> --hält--> Filter [nützlich]

2. Pumpe (1 mangelhafte Funktion: 1 übermäßig)
   Braucht einen neuen Funktionsträger:
     Pumpe --fördert--> Wasser [nützlich]
       A: Die Komponente „Wasser“ wird behalten. Wird die Funktion „fördert“ an ihr trotzdem nicht mehr gebraucht?
       B: Kann die Komponente „Wasser“ die Funktion „fördert“ an sich selbst übernehmen?
       C: Kann eine andere verbleibende Komponente die Funktion „fördert“ an „Wasser“ übernehmen?
          - Filter (bereits eine Funktion an „Wasser“)
          - Ventil (bereits eine Funktion an „Wasser“)
     Pumpe --drückt--> Ventil [übermäßig]
       A: Wird die Funktion „drückt“ an „Ventil“ nicht mehr gebraucht, zum Beispiel weil die Komponente „Ventil“ ebenfalls entfällt?
       B: Kann die Komponente „Ventil“ die Funktion „drückt“ an sich selbst übernehmen?
       C: Kann eine andere verbleibende Komponente die Funktion „drückt“ an „Ventil“ übernehmen?
          - kein Hinweis im Modell; andere Komponenten, auch von außerhalb des Modells, können infrage kommen

3. Ventil (0 mangelhafte Funktionen)
   Braucht einen neuen Funktionsträger:
     Ventil --stoppt--> Wasser [nützlich]
       A: Die Komponente „Wasser“ wird behalten. Wird die Funktion „stoppt“ an ihr trotzdem nicht mehr gebraucht?
       B: Kann die Komponente „Wasser“ die Funktion „stoppt“ an sich selbst übernehmen?
       C: Kann eine andere verbleibende Komponente die Funktion „stoppt“ an „Wasser“ übernehmen?
          - Pumpe (bereits eine Funktion an „Wasser“)
          - Filter (bereits eine Funktion an „Wasser“)
   Entfällt mit der Komponente:
     Pumpe --drückt--> Ventil [übermäßig]

4. Halter <1> (0 mangelhafte Funktionen)
   Braucht einen neuen Funktionsträger:
     Halter <1> --hält--> Filter [nützlich]
       A: Wird die Funktion „hält“ an „Filter“ nicht mehr gebraucht, zum Beispiel weil die Komponente „Filter“ ebenfalls entfällt?
       B: Kann die Komponente „Filter“ die Funktion „hält“ an sich selbst übernehmen?
       C: Kann eine andere verbleibende Komponente die Funktion „hält“ an „Filter“ übernehmen?
          - kein Hinweis im Modell; andere Komponenten, auch von außerhalb des Modells, können infrage kommen"""

private const val CAUSE_EN =
    """Cause chain: 4 causes, 3 root causes
Questions to answer, not decisions.

Target: Seal *leaks*
  any of these is enough (OR): C1, C2
C1. 1. Seal is worn
  chain ends: not examined further
C2. Seal seat is cracked
  all of these are needed (AND): C3, C4
C3. Water expands when it freezes
  chain ends: natural phenomenon
C4. Budget for a heater
  chain ends: beyond the control of the project

Root causes and their paths to the target
  C1 -> target
  C3 -> C2 -> target
  C4 -> C2 -> target

Which of these is a key disadvantage?
These do not break it alone, because another cause remains (OR):
  C1. Why does "1. Seal is worn" occur? The chain was not examined further here.
  C2. Can "Seal seat is cracked" be eliminated directly, even if its causes remain?
  C3. "Water expands when it freezes" is a natural phenomenon. Can its effect be prevented instead?
  C4. Is "Budget for a heater" really beyond the control of the project? If so, which of its effects can be eliminated?"""

private const val CAUSE_DE =
    """Ursachenkette: 4 Ursachen, 3 Grundursachen
Fragen zum Beantworten, keine Entscheidungen.

Ziel-Nachteil: Seal *leaks*
  jede für sich genügt (ODER): C1, C2
C1. 1. Seal is worn
  Ende der Kette: nicht weiter untersucht
C2. Seal seat is cracked
  alle zusammen (UND): C3, C4
C3. Water expands when it freezes
  Ende der Kette: Naturphänomen
C4. Budget for a heater
  Ende der Kette: außerhalb der Kontrolle des Projekts

Grundursachen und ihre Wege zum Ziel-Nachteil
  C1 -> Ziel
  C3 -> C2 -> Ziel
  C4 -> C2 -> Ziel

Welche davon ist ein Schlüsselnachteil?
Diese unterbrechen sie nicht allein, weil eine andere Ursache bleibt (ODER):
  C1. Warum tritt „1. Seal is worn“ auf? Die Kette wurde hier nicht weiter untersucht.
  C2. Lässt sich „Seal seat is cracked“ direkt beseitigen, auch wenn die Ursachen davon bestehen bleiben?
  C3. „Water expands when it freezes“ ist ein Naturphänomen. Lässt sich stattdessen die Wirkung verhindern?
  C4. Liegt „Budget for a heater“ wirklich außerhalb der Kontrolle des Projekts? Falls ja, welche der Wirkungen davon lassen sich beseitigen?"""
