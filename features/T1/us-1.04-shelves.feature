@T1 @US-1.04
Feature: US-1.04 Organise books on shelves
  As the admin
  I want to group my books on shelves I create
  So that I can keep study books apart from novels and share shelves later

  Background:
    Given the library contains the books "Dracula", "Emma" and "Calculus I"

  @domain @approved
  Scenario: Create a shelf
    When I create the shelf "Novels"
    Then the shelves are "Novels"

  @domain @approved
  Scenario: Shelf names are unique, ignoring case
    Given the shelf "Novels" exists
    When I create the shelf "novels"
    Then I see the message "A shelf called \"Novels\" already exists"
    And the shelves are "Novels"

  @domain @approved
  Scenario: Rename a shelf
    Given the shelf "Novels" contains "Dracula"
    When I rename the shelf "Novels" to "Fiction"
    Then the shelves are "Fiction"
    And the shelf "Fiction" contains "Dracula"

  @domain @approved
  Scenario: A book can sit on several shelves
    Given the shelves "Novels" and "Gothic" exist
    When I put "Dracula" on the shelves "Novels" and "Gothic"
    Then the shelf "Novels" contains "Dracula"
    And the shelf "Gothic" contains "Dracula"

  @domain @approved
  Scenario: Remove a book from a shelf
    Given the shelf "Novels" contains "Dracula" and "Emma"
    When I remove "Emma" from the shelf "Novels"
    Then the shelf "Novels" contains "Dracula"
    And the library still contains "Emma"

  @domain @approved
  Scenario: Deleting a shelf keeps its books
    Given the shelf "Novels" contains "Dracula" and "Emma"
    When I delete the shelf "Novels"
    Then there are no shelves
    And the library contains 3 books

  @domain @approved
  Scenario: Shelves keep the order I choose
    Given the shelves "Novels", "Study" and "Gothic" exist in this order
    When I move "Gothic" to the first position
    Then the shelves are "Gothic, Novels, Study"

  @ui @approved
  Scenario: Show only the books of one shelf
    Given the shelf "Study" contains "Calculus I"
    When I select the shelf "Study" in the library
    Then the library grid shows only "Calculus I"
