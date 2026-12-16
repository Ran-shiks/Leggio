@T2 @US-2.02
Feature: US-2.02 Give each colour a meaning
  As the admin
  I want to name the five highlight colours
  So that each colour means something, for example yellow for "important"

  @domain @approved
  Scenario: Colours have default names
    Given Leggio has just been installed
    Then the colour names are:
      | colour | name      |
      | 1      | Yellow    |
      | 2      | Green     |
      | 3      | Blue      |
      | 4      | Pink      |
      | 5      | Orange    |

  @domain @approved
  Scenario: Rename a colour
    When I rename colour 1 to "Important"
    Then the name of colour 1 is "Important"

  @domain @approved
  Scenario: A colour name cannot be empty
    When I rename colour 1 to ""
    Then I see the message "The colour name cannot be empty"
    And the name of colour 1 is "Yellow"

  @web @approved
  Scenario: The colour picker shows the names
    Given colour 2 is named "To quote"
    And I am reading the EPUB "Dracula"
    When I select some text
    Then the colour picker shows "To quote" next to colour 2
