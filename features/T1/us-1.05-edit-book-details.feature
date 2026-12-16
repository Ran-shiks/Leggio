@T1 @US-1.05
Feature: US-1.05 Edit title, author and cover
  As the admin
  I want to correct the details of a book
  So that PDFs with wrong or missing metadata still look right

  Background:
    Given the library contains a book with title "scan_0042" and no author

  @domain @approved
  Scenario: Change title and author
    When I change the title to "Il nome della rosa" and the author to "Umberto Eco"
    Then the book title is "Il nome della rosa"
    And the book author is "Umberto Eco"
    And searching for "rosa" finds the book

  @domain @approved
  Scenario: The title cannot be empty
    When I change the title to ""
    Then I see the message "The title cannot be empty"
    And the book title is "scan_0042"

  @ui @approved
  Scenario: Replace the cover with an image from the phone
    When I choose "Change cover" and pick the image "rosa-cover.jpg"
    Then the library shows "rosa-cover.jpg" as the cover of the book

  @domain @approved
  Scenario: Edited details are kept when the same file is imported again
    Given I changed the title to "Il nome della rosa"
    When I import the same file again
    Then the import is skipped as a duplicate
    And the book title is "Il nome della rosa"
