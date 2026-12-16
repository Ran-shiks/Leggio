@T1 @US-1.14
Feature: US-1.14 Continue reading from the top of the library
  As the admin
  I want the books I am reading at the top of the library
  So that I can go back to them with one tap

  @ui @approved
  Scenario: The row shows the books being read, most recent first
    Given "Dracula" was last read on 2026-12-14 and "Emma" on 2026-12-10, both "reading"
    When I open the library
    Then the "Continue reading" row shows "Dracula" then "Emma"
    And each card shows the progress and a "Continue" button

  @ui @approved
  Scenario: The row shows at most 5 books
    Given 7 books have status "reading"
    When I open the library
    Then the "Continue reading" row shows 5 books

  @ui @approved
  Scenario: The row is hidden when it would be empty or while searching
    Given no book has status "reading"
    When I open the library
    Then there is no "Continue reading" row
    Given "Dracula" has status "reading"
    When I search for "emma"
    Then there is no "Continue reading" row
