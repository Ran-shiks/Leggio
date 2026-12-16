@T1 @US-1.15
Feature: US-1.15 Turn pages by swiping
  As the admin
  I want to turn pages by swiping with a finger
  So that I read the way I do on paper

  @web @approved
  Scenario: Swiping right to left shows the next page
    Given "Dracula" is open in the reader on a touch screen in paged mode
    When I swipe from right to left
    Then the next page is shown

  @web @approved
  Scenario: Swiping left to right shows the previous page
    Given "Dracula" is open in the reader on a touch screen in paged mode at page 3
    When I swipe from left to right
    Then the previous page is shown

  @web @approved
  Scenario: Swiping from the bottom to the top shows the next page
    Given "Dracula" is open in the reader on a touch screen in paged mode
    When I swipe from the bottom to the top
    Then the next page is shown

  @web @approved
  Scenario: A short drag or a text selection does not turn the page
    Given "Dracula" is open in the reader on a touch screen in paged mode
    When I drag my finger less than 40 pixels
    Then the page does not change
