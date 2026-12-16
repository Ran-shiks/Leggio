@T1 @US-1.06
Feature: US-1.06 Delete a book
  As the admin
  I want to remove a book I no longer need
  So that my library and my phone's storage stay clean

  In T1 the confirmation is simple. T2 adds the annotation counts and the export button.

  Background:
    Given the library contains "Dracula" on the shelf "Novels"
    And I have read "Dracula" up to 30%

  @domain @approved
  Scenario: Delete a book after confirming
    When I delete "Dracula" and confirm
    Then the library does not contain "Dracula"
    And the book file and its cover are removed from the app's storage
    And the shelf "Novels" is empty
    And no reading position is left for "Dracula"

  @ui @approved
  Scenario: Cancelling keeps the book
    When I choose "Delete" on "Dracula"
    And I tap "Cancel" in the confirmation
    Then the library contains "Dracula"

  @domain @approved
  Scenario: A deleted book can be imported again
    Given I deleted "Dracula"
    When I import the same file again
    Then the library contains "Dracula"
    And "Dracula" has status "to read"
