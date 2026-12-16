@T3 @US-3.16
Feature: US-3.16 The reading area fits the PC screen
  As the admin reading on a wide PC screen
  I want the book to use the space of the window, and to adjust it
  So that the page is never a thin strip in the middle of a 16:9 screen

  @web @approved
  Scenario: The reading column grows with the window
    Given "Dracula" is open in a browser connected as the admin at 1280 x 720
    Then the reading column is between 600 and 760 pixels wide
    When I resize the window to 1920 x 1080
    Then the reading column is wider than before
    And the reading column is at least 50% of the window width

  @web @approved
  Scenario Outline: Choose the reading width
    Given "Dracula" is open in a browser connected as the admin at 1920 x 1080
    When I choose the reading width "<width>"
    Then the reading column width is about <share>% of the space available for the book
    And the choice is remembered after reloading the page

    Examples:
      | width  | share |
      | Narrow | 33    |
      | Medium | 55    |
      | Wide   | 78    |
      | Full   | 100   |

  @web @approved
  Scenario: A PDF can fit the width or the whole page
    Given the PDF "Thinking in Systems" is open in a browser connected as the admin at 1920 x 1080
    When I choose "Fit width"
    Then the page is as wide as the reading column
    When I choose "Fit page"
    Then the whole page height is visible without scrolling

  @web @approved
  Scenario: Margin notes still fit next to a wider column
    Given "Dracula" is open in a browser connected as the admin at 1920 x 1080
    And the view is "Margin notes"
    When I choose the reading width "Wide"
    Then the notes column does not overlap the text
    And the notes column is fully inside the window

  @web @approved
  Scenario: The phone is not affected
    Given "Dracula" is open in the reader on a touch screen
    Then the reading column fills the screen width as before
    And there is no reading width setting
