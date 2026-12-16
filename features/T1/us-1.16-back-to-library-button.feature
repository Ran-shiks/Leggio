@T1 @US-1.16
Feature: US-1.16 A button to go back to the library while reading
  As the admin
  I want a button on the reading screen that takes me back to the library
  So that I never have to hunt for the way out

  @ui @approved
  Scenario: The button is visible without opening any bar
    Given "Dracula" is open in the reader and the bars are hidden
    Then I see the "Back to library" button

  @ui @approved
  Scenario: The button returns to the library
    Given "Dracula" is open in the reader and the bars are hidden
    When I press the "Back to library" button
    Then I see the library
    And "Dracula" keeps its reading position

  @ui @approved
  Scenario: The button does not cover the text or block page turning
    Given "Dracula" is open in the reader and the bars are hidden
    When I tap the right edge of the page
    Then the next page is shown
    And the "Back to library" button is still visible
