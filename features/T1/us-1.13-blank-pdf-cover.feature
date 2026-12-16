@T1 @US-1.13
Feature: US-1.13 A blank first page does not become the cover
  As the admin
  I want PDFs whose first page is blank to get the placeholder cover
  So that the library never shows empty white tiles

  @domain @approved
  Scenario: A blank first page gives the placeholder
    Given a PDF whose first page is at least 98% one single colour
    When I import it
    Then the book has no cover file
    And the library shows a placeholder cover with the book title

  @domain @approved
  Scenario: A normal first page is still the cover
    Given a PDF whose first page has a picture and text
    When I import it
    Then the book has a cover rendered from page 1
