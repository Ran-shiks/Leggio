@T2 @US-2.05
Feature: US-2.05 Annotations panel
  As the admin
  I want to see all my highlights, notes and bookmarks of a book in one list
  So that I can review them and jump to any of them

  Background:
    Given "Dracula" has these annotations:
      | type      | colour | quote                            | note             | position |
      | highlight | 2      | The castle is a veritable prison | Compare with ch1 | 30%      |
      | highlight | 1      | I am the last of my race         |                  | 12%      |
      | bookmark  |        |                                  |                  | 55%      |
      | highlight | 2      | Listen to them                   |                  | 8%       |

  @web @approved
  Scenario: The panel lists annotations in reading order
    When I open the annotations panel
    Then the panel lists, in this order: "Listen to them", "I am the last of my race", "The castle is a veritable prison", "Bookmark 55%"

  @web @approved
  Scenario: Each entry shows colour name, chapter and note
    When I open the annotations panel
    Then the entry "The castle is a veritable prison" shows the colour name, its chapter and the note "Compare with ch1"

  @web @approved
  Scenario Outline: Filter the panel
    When I open the annotations panel
    And I filter by "<filter>"
    Then the panel shows <count> entries

    Examples:
      | filter     | count |
      | colour 2   | 2     |
      | with notes | 1     |
      | bookmarks  | 1     |

  @web @approved
  Scenario: Tap an entry to jump there
    Given I am reading "Dracula" at 90%
    When I tap the entry "I am the last of my race" in the annotations panel
    Then the text "I am the last of my race" is on the page shown

  @web @approved
  Scenario: A highlight whose text can no longer be found
    Given the highlight "Listen to them" points to a place where that text is not present
    When I open the annotations panel
    Then the entry "Listen to them" is marked "Position not found"
    And tapping it shows the quote without jumping
