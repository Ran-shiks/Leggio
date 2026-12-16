@T2 @US-2.11
Feature: US-2.11 Highlights stay on the right words
  As the admin
  I want my highlights to stay on the same words whatever the settings
  So that I can trust my annotations

  @web @approved
  Scenario Outline: Highlights survive a change of layout
    Given the text "The castle is a veritable prison" is highlighted with colour 2
    When I change <setting>
    Then exactly the text "The castle is a veritable prison" is highlighted with colour 2

    Examples:
      | setting                              |
      | the font size to 150%                |
      | the font to "Sans"                   |
      | from page mode to continuous scroll  |
      | the screen width from phone to PC    |

  @web @approved
  Scenario: The quote finds the text when the position is off
    Given a highlight whose CFI points a few words away from its quote "The castle is a veritable prison"
    When I open the page
    Then exactly the text "The castle is a veritable prison" is highlighted
