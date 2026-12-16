@T3 @US-3.09
Feature: US-3.09 Keyboard shortcuts on the PC
  As the admin
  I want to read and annotate with the keyboard
  So that I can study on the PC without reaching for the mouse

  Background:
    Given the server is running
    And "Dracula" is open in a browser connected as the admin

  @web @approved
  Scenario Outline: Highlight the selection with a number key
    When I select the text "The castle is a veritable prison"
    And I press the key "<key>"
    Then the text "The castle is a veritable prison" is highlighted with colour <colour>

    Examples:
      | key | colour |
      | 1   | 1      |
      | 3   | 3      |
      | 5   | 5      |

  @web @approved
  Scenario Outline: Other shortcuts
    When I press "<keys>"
    Then <result>

    Examples:
      | keys        | result                                        |
      | ArrowRight  | the reader shows the next page                |
      | ArrowLeft   | the reader shows the previous page            |
      | B           | the current page is bookmarked                |
      | Control+F   | the search in the book opens                  |

  @web @approved
  Scenario: N adds a note to the selection
    When I select the text "I am the last of my race"
    And I press "N"
    Then a note editor opens for "I am the last of my race"

  @web @approved
  Scenario: Shortcuts do not fire while typing a note
    Given the note editor is open
    When I type "1 and 2"
    Then the note contains "1 and 2"
    And no highlight colour has changed
