@T2 @US-2.09
Feature: US-2.09 Reading settings
  As the admin
  I want to adjust how the text looks
  So that reading is comfortable on every screen

  Settings are saved per device.

  @web @approved
  Scenario Outline: Change the theme
    Given I am reading the EPUB "Dracula"
    When I choose the theme "<theme>"
    Then the page background is <background> and the text is <text>

    Examples:
      | theme | background | text       |
      | Light | white      | dark grey  |
      | Dark  | black      | light grey |
      | Sepia | sepia      | dark brown |

  @web @approved
  Scenario: Change font, size, line spacing and margins
    Given I am reading the EPUB "Dracula"
    When I choose the font "Serif", size 120%, line spacing 1.6 and wide margins
    Then the text uses those settings
    And the reading position stays on the same passage

  @web @approved
  Scenario: Switch between pages and continuous scrolling
    Given I am reading the EPUB "Dracula" in page mode
    When I choose continuous scrolling
    Then the book scrolls vertically
    And the reading position stays on the same passage

  @web @approved
  Scenario: Zoom a PDF
    Given I am reading the PDF "Thinking in Systems"
    When I set the zoom to 150%
    Then the page is shown at 150%

  @web @approved
  Scenario: Crop the white margins of a PDF
    Given I am reading the PDF "Thinking in Systems"
    When I turn on "Crop margins"
    Then the white margins around the text are hidden

  @web @approved
  Scenario: Settings are remembered on this device
    Given I chose the theme "Sepia" and size 120%
    When I open another book
    Then the theme is "Sepia" and the size is 120%

  @domain @approved
  Scenario: Settings belong to the device
    Given the device "local" has the theme "Sepia"
    When another device of the admin sets the theme "Dark"
    Then the device "local" still has the theme "Sepia"
