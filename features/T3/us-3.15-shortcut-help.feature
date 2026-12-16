@T3 @US-3.15
Feature: US-3.15 List of keyboard shortcuts
  As the admin
  I want to see the keyboard shortcuts while reading on the PC
  So that I do not have to remember them

  @web @approved
  Scenario: Question mark opens the list
    Given "Dracula" is open in a browser connected as the admin
    When I press "?"
    Then I see the list of keyboard shortcuts
    When I press "Escape"
    Then the list closes
