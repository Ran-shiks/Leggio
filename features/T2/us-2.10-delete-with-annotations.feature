@T2 @US-2.10
Feature: US-2.10 Warning before deleting a book with annotations
  As the admin
  I want to know what I lose before deleting a book
  So that I do not throw away my notes by mistake

  This replaces the simple confirmation of US-1.06.

  @domain @approved
  Scenario: Count what will be deleted
    Given "Dracula" has 34 highlights and 12 notes of the admin
    When I ask what deleting "Dracula" would remove
    Then the answer is 34 highlights and 12 notes for the admin

  @ui @approved
  Scenario: The confirmation shows the counts
    Given "Dracula" has 34 highlights and 12 notes
    When I choose "Delete" on "Dracula"
    Then I see "34 highlights and 12 notes will be deleted"
    And I see the buttons "Export annotations first", "Delete" and "Cancel"

  @ui @approved
  Scenario: Export before deleting
    Given the delete confirmation for "Dracula" is open
    When I tap "Export annotations first"
    Then the share sheet opens with "Dracula - annotations.md"
    And after sharing I return to the delete confirmation

  @ui @approved
  Scenario: A book without annotations uses the simple confirmation
    Given "Emma" has no annotations
    When I choose "Delete" on "Emma"
    Then I see "Delete \"Emma\"?" without counts
