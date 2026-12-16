@T2 @US-2.03
Feature: US-2.03 Write notes in the margin
  As the admin
  I want to attach a note to a highlighted passage
  So that I can keep my thoughts next to the text they refer to

  A note always belongs to a highlight. Adding a note to plain text first highlights it with colour 1.

  Background:
    Given I am reading the EPUB "Dracula"

  @web @approved
  Scenario: Add a note to a highlight
    Given the text "The castle is a veritable prison" is highlighted with colour 2
    When I tap the highlight and write the note "Compare with chapter 1"
    Then a note icon is shown in the margin next to the highlight
    And the highlight has the note "Compare with chapter 1"

  @web @approved
  Scenario: Add a note to text that is not highlighted
    When I select the text "I am the last of my race" and choose "Add note"
    And I write the note "Key line"
    Then the text "I am the last of my race" is highlighted with colour 1
    And the highlight has the note "Key line"

  @web @approved
  Scenario: Open a note from the margin
    Given the highlight "The castle is a veritable prison" has the note "Compare with chapter 1"
    When I tap the note icon in the margin
    Then I see the note "Compare with chapter 1"

  @web @approved
  Scenario: Edit a note
    Given the highlight "The castle is a veritable prison" has the note "Compare with chapter 1"
    When I change the note to "Compare with chapters 1 and 4"
    Then the highlight has the note "Compare with chapters 1 and 4"

  @web @approved
  Scenario: Removing the note keeps the highlight
    Given the text "The castle is a veritable prison" is highlighted with colour 2
    And the highlight "The castle is a veritable prison" has the note "Compare with chapter 1"
    When I delete the note
    Then the text "The castle is a veritable prison" is highlighted with colour 2
    And no note icon is shown next to it
