@T2 @US-2.07
Feature: US-2.07 Table of contents and progress
  As the admin
  I want to move through a book by chapter and see how much is left
  So that I can plan my reading

  @web @approved
  Scenario: Jump to a chapter from the table of contents
    Given I am reading the EPUB "Dracula" at 5%
    When I open the table of contents and choose "Chapter 7"
    Then the reader shows the start of "Chapter 7"

  @web @approved
  Scenario: Nested chapters are shown as a tree
    Given an EPUB whose table of contents has "Part One" containing "Chapter 1" and "Chapter 2"
    When I open the table of contents
    Then "Chapter 1" and "Chapter 2" are shown inside "Part One"

  @web @approved
  Scenario: The current chapter is marked in the table of contents
    Given I am reading "Dracula" in "Chapter 7"
    When I open the table of contents
    Then "Chapter 7" is marked as the current chapter

  @web @approved
  Scenario: A PDF uses its outline as table of contents
    Given the PDF "Thinking in Systems" has an outline with "Part One" on page 11
    When I open the table of contents and choose "Part One"
    Then the progress reads "Page 11 of 240"

  @web @approved
  Scenario: A PDF without outline offers "Go to page"
    Given the PDF "scanned.pdf" has no outline and 50 pages
    When I open the table of contents
    Then I can type a page number between 1 and 50
    When I type 25
    Then the progress reads "Page 25 of 50"

  @web @approved
  Scenario: Estimated time left in the chapter
    Given I have been reading "Dracula" for at least 5 pages
    When I look at the progress
    Then it shows the time left in the chapter, rounded to the minute, for example "12 min left in chapter"
